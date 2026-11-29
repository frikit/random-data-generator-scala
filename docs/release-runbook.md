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
  it and moves `developmentVersion` on, so MiMa protects the released API (`mimaFailOnNoPrevious` turns on with it).
- **Consumer checks.** The examples run against the published release on Maven Central, without `.rdg-local-repo/`.

## Public API compatibility

Before the first release there is no baseline and `mimaReportBinaryIssues` compares nothing. See
[determinism and compatibility](development/determinism-and-compatibility.md#public-api) for what MiMa does and does
not see.
