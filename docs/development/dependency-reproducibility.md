# Dependency reproducibility

The build pins every dependency and plugin to an exact version, GitHub Actions to a commit SHA and the Mill launcher
of CI to a SHA-256. `dependency-checksums.txt` holds the SHA-256 of every jar the build resolves, the random-data-generator-core release
included, with one exception: a development build of core, which is built locally from a pinned commit.

## Repository policy

sbt resolves from two repositories only (`ThisBuild / externalResolvers` in `build.sbt`): Maven Central, and
`.rdg-local-repo/`, a Maven repository at the repository root that `scripts/verify_examples_local.sh` fills with
these modules, and `scripts/install_core.sh` with a development build of core when `coreVersion` names one.
Neither Maven local (`~/.m2`) nor Ivy local (`~/.ivy2/local`) takes part: either can hold entries, such as a POM
without its jar, that shadow Maven Central.
`.rdg-local-repo/` is outside `target/`, so `sbt clean` keeps it, and git ignores it. The compiler bridges
(`scalaCompilerBridgeResolvers`, set in every project through `bridgeSettings`, since sbt defines it per project and
a `ThisBuild` value would be shadowed) and the meta-build (`externalResolvers` and `scalaCompilerBridgeResolvers` in
`project/plugins.sbt`) resolve from Maven Central alone: sbt's defaults for them put Ivy local first.
`show scalaCompilerBridgeResolvers`, in the build and after `reload plugins`, lists Maven Central alone for every
project. For Scala 3 the bridge (`scala3-sbt-bridge`) is a jar of `update`; the Scala 2.12 bridge of the meta-build is
compiled from sources resolved through these resolvers.

At load, `Global / onLoad` refuses a core that does not match, and each module's `update` checks again, because the
sbt shell lets a developer ignore a failed load ("(i)gnore").

The examples resolve from Maven Central and `.rdg-local-repo/` the same way: the sbt example through
`externalResolvers`, the Mill example through `repositoriesTask`, which Mill would otherwise follow with coursier's
defaults, Ivy local and Maven Central. They are consumer simulations and have no checksum list of their own.

## Moving the pinned core

`coreVersion` is the core version that these modules build against, and `coreRevision` the full SHA of a commit on
core's `main`; the java and kotlin repositories pin the same core. A core release, such as `0.1.0`, comes from Maven
Central: `coreRevision` names the commit that it holds, `install_core.sh` does nothing, and the core jar is verified
like any other. A development build is `<X.Y.Z>-dev.` followed by the first 12 characters of `coreRevision`, such as
`0.2.0-dev.<sha12>`, where `X.Y.Z` is core's next release: its development line without `-SNAPSHOT`, so the build
sorts after the release before it. The checks accept any `X.Y.Z` of three numbers:
`scripts/install_core.sh` builds that commit with core's own build and verification metadata, from the sibling checkout `../random-data-generator-core` (or
`RDG_CORE_DIR`) when it has the commit and from GitHub otherwise, publishes it into `.rdg-local-repo/` with Gradle's
`publishToMavenLocal -Dmaven.repo.local=.rdg-local-repo`, and writes a marker next to the jar with the commit and the
jar's SHA-256. At every load, `project/RdgBuild.scala` (`Global / onLoad` in `build.sbt`) refuses a core whose
version, marker or digest does not match. To move the pin to a development build, in one pull request:

1. Land the core change on core's `main` on GitHub first. With a sibling checkout the script checks the sibling's own
   `main`, but CI clones GitHub, so an unpushed commit passes locally and fails in CI.
2. Set `coreRevision` and `coreVersion` together; the gate, the script and the build refuse a pair that does not
   match.
3. Set the same core version as the default of `rdg.core.version` in `examples/scala-sbt/build.sbt` and
   `examples/scala-mill/build.mill`; `verify_documentation_facts.sh` checks both.
4. Run `./scripts/install_core.sh`. If the new core adds or updates a runtime dependency, record its checksums as
   below.
5. Run the full gate and `./scripts/verify_examples_local.sh`, and read each failure as
   [testing](testing.md#tests-and-the-pinned-core) describes.
6. Add a `CHANGELOG.md` entry when users can notice the new core.

To move to a core release, set `coreVersion` to it, leaving `coreRevision` at a commit that the release holds, and
set the examples' default as in step 3. Check the downloaded core jar with
`gh attestation verify --repo frikit/random-data-generator-core <jar>`, record it with
`./scripts/verify_dependency_checksums.sh --write` as below, and follow steps 5 and 6.

## The dependency checksums

`scripts/verify_dependency_checksums.sh` asks sbt (with `--no-global`, so no user plugin or setting takes part) for
every jar of:

- each project's `update`, all configurations, with coverage on: the libraries, the test frameworks, the Scala 3
  compiler and scaladoc tools, and, in the root project's hidden `rdg-scalafmt` configuration, the scalafmt-core
  version of `.scalafmt.conf`, which sbt-scalafmt downloads at run time outside every classpath;
- each project's Scala instance and its compiler bridge;
- each module's release at `apiBaselineVersion`, the jar that `mimaReportBinaryIssues` compares it with
  (`mimaPreviousClassfiles`), which MiMa resolves outside `update`, and without its dependencies, so a baseline that
  depends on an older core brings no jar of its own;
- the meta-build, after `reload plugins`: the plugins, their dependencies, sbt's own jars from its boot directory, and,
  in its hidden `rdg-bridge` configuration, the compiler-bridge sources (`scalaCompilerBridgeSource`) from which sbt
  compiles the meta-build's Scala 2.12 bridge, with their dependencies.

Each jar is keyed by its path in the coursier cache (`https/repo1.maven.org/maven2/...`) or in sbt's boot directory
(`sbt-boot/...`), so the list is the same on every machine and in CI, which starts each job with an empty cache. The
development core is left out by its name and location (`random-data-generator-core-<X.Y.Z>-dev.<sha12>.jar` in
`.rdg-local-repo/`); a released core is verified like any other jar. The script fails on a jar whose digest
differs, a jar the list lacks, and an entry that is no longer resolved; a jar from anywhere else stops it too.

CI runs it with `--whole-cache`: each job starts with an empty coursier cache, so after the build every jar in that
cache must be in the list, by its path or as one of sbt's own jars (an `sbt-boot/` entry of the same file name and
digest). That catches a jar that sbt or a plugin fetches outside every task the script asks; it is how the bridge
sources above were found.

It was proven in fresh clones with an empty scratch `COURSIER_CACHE`: after the CI steps, all 195 jars of the cold
cache were covered and the list matched; a zip entry added to the cached `munit-diff_3-1.3.6.jar`, and later to
`compiler-bridge_2.12-1.12.1-sources.jar`, failed it ("changed"); a list without `junit-4.13.2.jar` and with an entry
nothing resolves failed it ("not in the list", "no longer resolved"); a jar planted in the cache failed
`--whole-cache` ("in the coursier cache but in no entry") and passed the plain mode.

### What it does not cover

- **POMs and module files.** Only jars are hashed; the Gradle repositories of the family also record POMs.
- **The moment of the check.** It runs after sbt has loaded the plugins, so a tampered plugin jar has already run
  when the check fails. sbt itself is started by the sbt runner script (installed by the developer, or in CI by
  `sbt/setup-sbt`), which is not verified here.
- **A second resolution of scalafmt-core.** sbt-scalafmt resolves scalafmt-core on its own; the list holds what sbt
  resolves for the same module and version. In a cold run, every jar that sbt-scalafmt downloaded was in the list,
  but a later scalafmt version may resolve differently.
- **A warm cache.** Locally the cache holds other builds' jars, so `--whole-cache` only means something with an empty
  `COURSIER_CACHE`, as in CI; the plain mode sees only the jars of the tasks it asks.
- **The examples** and Mill's own jars.
- **Publisher identity.** Checksums give integrity once the list is reviewed; they do not prove who published a jar.

## Updating the checksums

Dependabot's `sbt` ecosystem (`.github/dependabot.yml`) proposes updates of `build.sbt`, `project/plugins.sbt` and
`project/build.properties`, with minor and patch updates grouped into one pull request a week, and of the sbt example.
It proposes neither Scala 3.4 or later, since the modules stay on the 3.3 LTS line (AGENTS.md rule 6), nor sbt 2,
whose migration is decided by hand; both are ignored for the main build and the sbt example. It cannot run the script, so its pull requests to the main build fail the checksum step until a maintainer records
the jars. Dependabot has no Mill ecosystem, and does not read `.scalafmt.conf`; those versions, and the Mill
example's, are updated by hand. After a reviewed update, a Dependabot one included:

1. Run `./scripts/verify_dependency_checksums.sh --write`, preferably with an empty `COURSIER_CACHE`, and review the
   diff of `dependency-checksums.txt`: every added or changed jar is explained by the update.
2. Check direct dependency and plugin versions against their Maven Central metadata, and a new GitHub Action commit
   against its release tag.
3. Run `./scripts/pre_commit_check.sh`, and add a `CHANGELOG.md` entry when the updated library reaches users
   through a published module's POM (core, ScalaTest, MUnit).
