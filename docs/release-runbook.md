# Release Runbook

How `random-data-generator-scala_3`, `random-data-generator-scalatest_3` and `random-data-generator-munit_3` are
published to Maven Central through the Central Portal (<https://central.sonatype.com>). The release workflow,
`.github/workflows/release-maven-central.yml`, runs only when the owner starts it by hand, on `main`, with the version
to release. It publishes the three modules at that version with sbt-ci-release, attests the build provenance of their
jars and POMs, tags the commit `v<version>` once Maven Central serves them, and creates the GitHub Release, whose notes
are the version's section of the changelog.

## One-time setup

### 1. Central Portal namespace

`io.github.frikit` is claimed in the Central Portal under the publisher's account for the whole family, and a
namespace covers every artifact under it. Verify at <https://central.sonatype.com> → "Namespaces".

### 2. GitHub repository secrets

The workflow needs four repository secrets, with the same names and the same values as in the other repositories of
the family, so the values that publish core publish these modules too:

| Secret | What it is |
| --- | --- |
| `CENTRAL_PORTAL_USERNAME` | The username half of a Central Portal user token (Account → "Generate User Token") |
| `CENTRAL_PORTAL_PASSWORD` | The password half of that token |
| `GPG_SIGNING_KEY` | The ASCII-armoured private signing key (`gpg --armor --export-secret-keys <key-id>`), raw or base64-encoded |
| `GPG_SIGNING_PASSWORD` | The passphrase of that key |

The Gradle repositories take the raw armoured key and sbt-ci-release takes it base64-encoded; the workflow accepts
either and encodes armoured text itself, so the secret can hold the value pasted into the other repositories. The
public half of the key must be on a public keyserver (for example `keys.openpgp.org`), or the Central Portal's
validation fails. A run stops before anything is built when any of the four secrets is missing.

## The release build

`sbt -Drdg.releaseVersion=<version>` is a release build (`releaseVersion` in `project/RdgBuild.scala`). It loads only
when `<version>` is `developmentVersion` without `-SNAPSHOT`, so a release publishes the version that `rdg.properties`
and the changelog name and no other. It gives every module that version, and publishes into sbt's local staging
directory, `target/sona-staging`, instead of `.rdg-local-repo/`. Every other build keeps `developmentVersion` and
`.rdg-local-repo/`: the examples, the MiMa check and its self-test with the `0.0.0-api-check` baseline are unchanged.
sbt-dynver, which sbt-ci-release brings, would read the version and whether it is a snapshot from git; `build.sbt`
sets both from `rdg.properties` instead.

The workflow runs sbt-ci-release's `ci-release` command in a release build. It imports the signing key into gpg, and
publishes a stable release only when `GITHUB_REF` names a tag, so the workflow hands it the tag that it made on the
runner. It then runs `clean`, `+publishSigned`, which writes each module's jar, sources jar, Scaladoc jar and POM, each
with its `.asc` signature, into the staging directory, and `CI_SONATYPE_RELEASE`, which the workflow sets to `version`
so that it uploads nothing. The plugin exits successfully when it decides to publish nothing ("doing nothing"); the
workflow fails then, and also when the staging directory lacks one of those twelve files or its signature, or holds
another jar or POM.

`actions/attest` then attests the build provenance of the twelve jars and POMs: a signed statement that this workflow
built those files from the release commit. Only after that does a second sbt process run `sonaRelease`, which zips the
staging directory, uploads it as one bundle, an AUTOMATIC deployment, and waits until the Central Portal has published
it; it neither builds nor signs. A failed attestation therefore leaves nothing on Maven Central. With `sonaUpload`
instead of `sonaRelease`, the deployment would wait for a manual "Publish" in the Portal.

The POMs carry the licence, SCM, developers and description that `build.sbt` sets, name no repository, and depend on
`random-data-generator-core` at `coreVersion`. The GitHub Release of a run that published has the attested jars and
POMs attached. No SBOM is attached: the Gradle repositories attach CycloneDX SBOMs, and an sbt counterpart is a
separate decision.

## Verifying a release

For releases after 0.1.0, a jar or POM from Maven Central or from the GitHub Release verifies with

```bash
gh attestation verify --repo frikit/random-data-generator-scala <jar>
```

0.1.0 was released before the workflow attested anything, so check its files by their signature instead:
`gpg --verify <jar>.asc <jar>` with the key `B6DBA677F8ECC7721326BB780660B893265D5AF4`, and the `.sha1` or `.md5`
checksums that Maven Central serves next to each file.

## Release facts

`./scripts/verify_release_facts.sh <version>` checks the release commit, and the workflow runs it first. It fails,
listing every problem, unless:

- `<version>` is a SemVer version, and `developmentVersion` is `<version>-SNAPSHOT`;
- `CHANGELOG.md` has a dated `## [<version>] - YYYY-MM-DD` section, its `[Unreleased]` link compares from
  `v<version>`, and its `[<version>]` link compares from the previous release, or for the first release names the tag;
- `latestGaVersion` still names the previous release in the changelog, or is empty before the first release: it names
  what Maven Central serves, and GitHub shows `main` at once;
- `coreVersion` is a core release, `MAJOR.MINOR.PATCH` without `-dev.`, and `dependency-checksums.txt` verifies its
  jar. `scripts/verify_dependency_checksums.sh` leaves out only the development core of `.rdg-local-repo/`, so a
  released core is verified like any other jar.

## Cutting a release

1. **Decide the version,** as [VERSIONING.md](../VERSIONING.md) defines it. The first release was `0.1.0`. Before
   1.0.0, a minor release, such as `0.2.0`, for new features and for removed or incompatibly changed public API or
   changed seeded output, and a patch release, such as `0.1.1`, for fixes only; from 1.0.0, SemVer. Every release
   needs a passing `sbt mimaReportBinaryIssues`, which lets a major release, or before 1.0.0 a minor one, break only
   what its accepted-breaks file lists; see [Public API compatibility](#public-api-compatibility).
2. **Build against a core release.** When core is a development build, move `coreVersion` to the core release on
   Maven Central that holds `coreRevision`, as [dependency reproducibility](development/dependency-reproducibility.md)
   describes, record its jar with `./scripts/verify_dependency_checksums.sh --write`, and land that in its own pull
   request.
3. **Land any last commits on `main`.** `./scripts/pre_commit_check.sh` and `./scripts/verify_examples_local.sh` must
   pass.
4. **Cut the release commit.** In `CHANGELOG.md`, promote `[Unreleased]` to `[<version>] - <YYYY-MM-DD>`, add a fresh
   empty `[Unreleased]` heading, and update the links at the bottom: `[Unreleased]` compares from `v<version>`, and
   `[<version>]` compares from the previous release (for the first release it names the tag,
   `…/releases/tag/v<version>`). Change nothing else: `latestGaVersion`, `developmentVersion`, and every sentence and
   coordinate that says what is released keep their values until Maven Central serves `<version>`. Run
   `./scripts/verify_release_facts.sh <version>` and `./scripts/verify_documentation_facts.sh`, and land the commit
   on `main` through a pull request.
5. **Start the workflow.** GitHub → "Actions" → "release-maven-central" → "Run workflow" on `main`, with `version`
   the SemVer version without a `v`.
6. **Watch it.**
   - "Check the release facts and the publishing secrets" refuses another branch, runs the facts check and requires
     the four secrets.
   - "Verify" runs every job of the CI workflow: the tests on Java 17, 21 and 25 with the coverage floors, the
     formatting, documentation, compilation and public API checks, the self-test of the API check, the dependency
     checksums and the examples.
   - "Publish to Maven Central" finds out what is already released (see [Recovery](#recovery)), converts the signing
     key, verifies the dependency checksums on its runner, tags the commit on the runner, signs the modules into the
     staging directory with `ci-release`, attests their jars and POMs, uploads them with `sonaRelease`, waits up to
     30 minutes until Maven Central serves the POM of each module, pushes the tag, and creates the GitHub Release
     with the changelog section and the sbt coordinates as notes and the attested jars and POMs attached.
7. **Close out.** Once Maven Central serves `<version>`, land a commit that sets `latestGaVersion` and
   `apiBaselineVersion` to it, moves `developmentVersion` on (for example to `0.1.1-SNAPSHOT`) together with the
   examples' default, deletes every accepted-breaks file, updates the sentences that say what is released, which
   `./scripts/verify_documentation_facts.sh` checks, and records the jars of the new baseline that MiMa compares with,
   with `./scripts/verify_dependency_checksums.sh --write`: review that the diff only replaces the previous
   baseline's jars with them, or adds them after the first release, and that each is the one on Maven Central. MiMa
   then protects the released API (`mimaFailOnNoPrevious` turns on with the baseline). Run the examples against the
   published release on Maven Central, without `.rdg-local-repo/`.

## Recovery

A version on Maven Central can never be replaced or taken back. The workflow pushes the tag only once Maven Central
serves the version, and before it publishes it finds out what is already released:

| Maven Central serves `<version>` | `v<version>` on GitHub | What the run does |
| --- | --- | --- |
| no | none | Publishes, tags and creates the release |
| yes | at the run's commit | Only makes sure that the GitHub Release exists |
| yes | none | A re-run of the run that published it tags that run's commit and creates the release; a new run stops, since it cannot tell whether `main` has moved since |
| no | any | Stops: a tag without the version on Maven Central was not made by the workflow |
| any | at another commit | Stops |

- **It failed before the "Publish to Maven Central" step started uploading,** in the facts, the secrets, a CI job,
  the build, the signing or the attestation: nothing is published. Fix the cause on `main` and start a new run.
- **It failed in or after the upload.** Look at the deployment at <https://central.sonatype.com> → "Deployments",
  named `io.github.frikit:random-data-generator-scala-build:<version>:` and a random suffix, after the build's root
  project, which uploads the bundle of all three modules. If it failed validation, nothing is published: fix the cause (often the public key missing from the keyserver)
  and start a new run. If it is publishing or published, wait until Maven Central serves the POM, then re-run the
  failed run ("Re-run all jobs"): it tags the run's commit, pushes the tag and creates the release without
  publishing again. A re-run before Maven Central serves the version uploads it again, so wait.
- **A run that did not publish builds and attests nothing.** The re-run above, and a run that only makes sure the
  GitHub Release exists, create the release without files. The attestation that the publishing run made still
  covers the files on Maven Central; attach them to the release by hand if wanted, after
  `gh attestation verify --repo frikit/random-data-generator-scala <file>` passes for each.
- **The GitHub Release is missing although the tag exists:** start a new run with the same version on the tagged
  commit, or create it by hand with `gh release create v<version> --verify-tag`.
- **GitHub no longer offers the re-run** (runs can be re-run for 30 days) and the tag is missing: tag the commit that
  the run printed (`git tag -a v<version> <commit> -m "Release v<version>"`), push the tag, and create the release
  by hand.

A published version that turns out to be wrong is never published again: release the next patch version.

## Public API compatibility

`sbt mimaReportBinaryIssues` compares each published module with the release that `apiBaselineVersion` in
`rdg.properties` names, and subtracts the breaks that the module's accepted-breaks file lists; see
[Accepted breaks](#accepted-breaks). The gate and CI run it. Before the first release there is no baseline and it
compares nothing. See [determinism and compatibility](development/determinism-and-compatibility.md#public-api) for
what MiMa does and does not see.

`./scripts/verify_api_compatibility_check.sh` exercises the check without a release. In a copy of the repository in
a temporary directory, it publishes the modules into the copy's `.rdg-local-repo/` as version `0.0.0-api-check`, with
a probe class and object added to the `scala` module, and runs the check against it: unchanged, which must pass, and
without the class and one method of the object, which must fail and list each break. Against that baseline it then
sets `developmentVersion` in the copy's `rdg.properties` and writes `scala/api/accepted-breaks-0.2.txt` or
`scala/api/accepted-breaks-2.0.txt` there: on a `0.2.0-SNAPSHOT` and a `2.0.0-SNAPSHOT` line the check passes only
when the file of the line lists every break, and fails on an unlisted, a stale and a duplicated entry; it passes with
build version `0.2.0` on the `0.2.0-SNAPSHOT` line; on `0.2.1-SNAPSHOT`, `2.1.0-SNAPSHOT`, `0.0.0-SNAPSHOT` and
`0.3.0-SNAPSHOT`, and without a baseline, the file `scala/api/accepted-breaks-0.2.txt` itself fails it. The full
pre-commit gate and CI's Java 21 test job run it, so the check is known to work before the first release sets
`apiBaselineVersion`; it reads the repository and deletes the copy, so it leaves nothing in the repository, in
`~/.m2` or in `~/.ivy2`.

A failure names each break on its own line, as MiMa describes it:

```text
[error] random-data-generator-scala breaks the 0.1.0 public API (2 incompatible changes):
[error]   class io.github.frikit.rdg.scaladsl.RemovedSinceBaseline does not have a correspondent in current version
[error]   method removedSinceBaseline()Int in object io.github.frikit.rdg.scaladsl.ApiCheckProbe does not have a correspondent in current version
```

During a major line or a `0.N` line, the first line of a failure also names the module's accepted-breaks file, as in
`random-data-generator-scala breaks the 0.1.0 public API (1 incompatible change not listed in scala/api/accepted-breaks-0.2.txt):`,
and the failure ends with how to list a break that the plan names. A pass prints, for each module,
`random-data-generator-scala: compatible with the 0.1.0 public API.`

### Accepted breaks

A major release is the only one that may break the public API, and only where its plan says so. Before 1.0.0, a `0.N`
minor release counts as a major release here: [VERSIONING.md](../VERSIONING.md) lets 0.2.0 break what 0.1.x offered,
and the check holds it to the same list. While `developmentVersion` in `rdg.properties` is a major `N.0.0-SNAPSHOT`,
each module may have `<module>/api/accepted-breaks-N.0.txt`, such as `scala/api/accepted-breaks-2.0.txt`, and while it
is a `0.N.0-SNAPSHOT`, `<module>/api/accepted-breaks-0.N.txt`, such as `scala/api/accepted-breaks-0.2.txt` (N is 1 or
more in both). The baseline stays at the last release of the previous line, and the check subtracts the breaks that
the file lists (`project/AcceptedBreaks.scala`):

- Each line names one break exactly as the check prints it: MiMa's description of the problem, such as
  `method removedSinceBaseline()Int in object io.github.frikit.rdg.scaladsl.ApiCheckProbe does not have a correspondent in current version`.
  Leading and trailing spaces, and the `[error]` or `[warn]` tag that sbt prints before each line, are ignored, so the
  lines of a failure can be pasted as they are.
- A blank line, or a line whose first character other than a space is `#`, is ignored. Put the reason above each
  entry: the plan item that names the break, and the replacement users move to.
- The check fails on a break that the file does not list, printing each one in the form to paste; on an entry that no
  break matches any more, printing each one to delete; and on an entry listed twice. So the file always lists exactly
  the breaks that the module makes. Without a baseline every entry is one that no break matches.
- It fails on any `accepted-breaks-*.txt` while the development line is neither a major `N.0.0-SNAPSHOT` nor a
  `0.N.0-SNAPSHOT`, and on one for another line, so no patch release, and from 1.0.0 on no minor release, ships a
  break. The line is read from `developmentVersion`, not the build version, so a release build of `N.0.0` or `0.N.0`
  still accepts the listed breaks. An empty or absent file accepts nothing, as on any other line.
- The breaks are those that MiMa's own report would list, after the filters that MiMa applies; the build sets none, and
  none may be added: the file is the only way to accept a break.

A pass names the accepted breaks:

```text
[info] random-data-generator-scala: compatible with the 0.1.0 public API (1 accepted break in scala/api/accepted-breaks-0.2.txt).
```

To add an entry:

1. Make the break in the pull request that implements the plan item, and run `sbt mimaReportBinaryIssues`.
2. Paste each line that the failure lists for that change into the module's file, under a comment that gives the
   reason, and list the change in the changelog under Removed or Changed.
3. Run the check again: it passes when the file lists exactly the module's breaks. Review by hand what MiMa does not
   see ([determinism and compatibility](development/determinism-and-compatibility.md#public-api)).

Review of the pull request approves each new entry as one that the release's plan names, and the owner approves the
merge. Reverting a break means deleting its entry too, or the check fails. When the release ships, its close-out moves
the baseline to `N.0.0` or `0.N.0` and deletes every accepted-breaks file.
