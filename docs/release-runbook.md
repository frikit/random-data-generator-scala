# Release Runbook

The release workflow is not written yet: publishing `random-data-generator-scala_3`, `-scalatest_3` and `-munit_3`
to Maven Central is step 9 of the family's plan, and needs its own design then. Nothing in this repository publishes
outside `.rdg-local-repo/` today (`ThisBuild / publishTo` in `build.sbt`).

## What a release will need

These are known now; the runbook will describe each step once the workflow exists.

- **A released core.** `coreVersion` in `rdg.properties` must be a core release on Maven Central, not a development
  version (`-dev.`). A release check must refuse a development core, and with it the checksum script's exclusion of
  the development core.
- **Publishing.** sbt's publishing to the Central Portal under `io.github.frikit`, with signed artifacts, sources and
  Scaladoc jars, and the POM data that `build.sbt` already sets (licence, SCM, developers).
- **SBOMs.** The Gradle repositories attach CycloneDX SBOMs; an sbt counterpart is a separate decision.
- **The API baseline.** After the release, the close-out commit sets `latestGaVersion` and `apiBaselineVersion` to
  it, moves `developmentVersion` on, and deletes every accepted-breaks file, so MiMa protects the released API
  (`mimaFailOnNoPrevious` turns on with it).
- **Consumer checks.** The examples run against the published release on Maven Central, without `.rdg-local-repo/`.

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
