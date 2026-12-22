# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Unreleased]

### Changed

- `random-data-generator-munit` builds against, and its POM depends on, MUnit 1.3.7 (was 1.3.6).

## [0.2.0] - 2026-12-12

### Changed

- Nothing in the modules that a user can notice: the public API, the seeded output and the published jars' code are
  the same as in 0.1.0. Only the build checks, the documentation and the release workflow changed.
- The modules build against, and their POMs depend on, `io.github.frikit:random-data-generator-core:0.2.0` from
  Maven Central. Core 0.2.0 changes nothing a user can notice, as the
  [core changelog](https://github.com/frikit/random-data-generator-core/blob/main/CHANGELOG.md) says.
- The release workflow attests the build provenance of each module's jar, sources jar, Scaladoc jar and POM before it
  uploads them to the Central Portal, and attaches them to the GitHub Release. For releases after 0.1.0,
  `gh attestation verify --repo frikit/random-data-generator-scala <jar>` verifies a downloaded jar; 0.1.0 is checked
  by its GPG signature and the checksums that Maven Central serves.

## [0.1.0] - 2026-12-11

### Added

- `io.github.frikit:random-data-generator-scala_3`, a new module: the session type `Rdg` (`Rdg(config)`,
  `Rdg.seeded(Long)`, `Rdg.seeded(String)`, `Rdg.unseeded()`), which holds a core `GeneratorConfig` and one
  `ObjectGenerator` per class so that repeated calls continue one stream; `rdg[A]`, `rdgList[A](n)` and
  `rdgGenerator[A]`, which take the given `Rdg` or a new unseeded one; the failure of `rdg[A]` and `rdgList[A](n)`
  for a root that is a scalar, an enum, a trait or an abstract class names the way out (a type override, and
  `objectSubtype` for a trait or an abstract class), while a failing type override or subclass named by `objectSubtype` keeps core's failure, and the
  generator that `rdgGenerator[A]` gives is core's, with core's failure when it generates (a Scala collection,
  `Option`, tuple or `Either` as `A` fails at the call, as in `rdg[A]`); `sample`, `take(n)` and `lazyList` on core's
  `Generator`; and a core `ObjectConstructionAdapter` that builds case classes through their constructor, keeps
  their defaults unless an override names the parameter or its type, applies a type override for a Scala type to
  parameters and to the elements of an `Option` or a collection alike, maps `Option`, `List`, `Vector`, `Seq`, `Set`,
  `Map`, `BigDecimal` and `BigInt`, and returns a case object's instance. After construction core fills a `var`
  that other code can set while it holds `0`, `false` or `null`; a `private var`, and any private field without a
  setter, keeps what the class gave it; a setter is an instance method `name_=` or `setName` that other code can
  call, with one parameter of the field's type, and an interface may give it. Two fields of one name, in the
  case class and a superclass, that are not both the class's own state or both properties fail with a message that
  names both classes, since core tells fields apart by name only. A generated null fails unless it is
  for an `Option`, as a parameter or inside a collection, where it is `None`. `objectNullProbability` leaves no
  parameter null, since the adapter declares each one that is not an `Option` required. A default
  and the content of a field override's value are passed as they are. An override for the Java collection that a parameter is generated as
  comes before a type override for its elements, and its elements become the declared Scala type. A generated
  `Set` and a generated `Map` are an insertion-ordered set and map of this module, so they iterate in the order
  the seed gave their entries, the same in every JVM run, find an entry by its hash code, are serializable when
  their entries are, and print as `Set(...)` and `Map(...)`; one that would lose an entry in conversion, as a `Map`
  whose keys core generated as the Java decimals `1.0` and `1.00`, fails and names the parameter instead of being
  smaller than its size constraint. The shapes it does not support, a case
  class that contains itself and a type parameter anywhere in a parameter's type among them, fail with a message
  that names the limit; the README lists them.
- `io.github.frikit:random-data-generator-scalatest_3`, a new module: `RdgSuite`, which gives each test of a
  synchronous ScalaTest suite its own session, seeded by `rdg.scalatest.seed` (config map, system property, or
  `RDG_SCALATEST_SEED`), else the suite's `rdgSeed`, else a random seed, and prints the seed and sbt and Mill replay
  commands, which select that test alone (`-t`), when the test fails, or when it passed and a teardown that runs after
  it below `RdgSuite`, such as the `afterEach` of a `BeforeAndAfterEach` mixed in before it, fails. A cancelled or a
  pending test is not reported, also when a teardown after it fails. The report's first line starts with
  `random-data-generator: test '<test>' of <suite> failed with seed <seed>`, whether the seed was random, pinned by
  `rdgSeed` or set for a replay. The session is on
  the test's thread only: in an `IO`, a `Future` or a thread the test starts, `rdgSession` fails and a session read on
  the test's thread is passed in with `using`. The module has its own seed contract and calls nothing of
  `random-data-generator-scala_3` but the public `Rdg`, so the two can be upgraded apart.
- `io.github.frikit:random-data-generator-munit_3`, a new module: the same `RdgSuite` for MUnit's `FunSuite`, seeded
  by `rdg.munit.seed` (system property, or `RDG_MUNIT_SEED`). Its replay commands select the test as
  `"<suite>.<test>"`, and run the whole suite where that could run another test, as for one of two tests of one
  name; a test whose `afterEach` fails after it passed is reported, also under a test transform of the suite itself,
  and one that an assumption skips is not. Like the ScalaTest module it has its own seed contract and calls only
  the public `Rdg`.
- The modules build against, and their POMs depend on, `io.github.frikit:random-data-generator-core:0.1.0` from
  Maven Central, whose changes are in the
  [core changelog](https://github.com/frikit/random-data-generator-core/blob/main/CHANGELOG.md).
  kRandom, which random-data-generator continues, had no Scala module, so these modules have no predecessor.
- The modules are compiled with Scala 3.3.9, the 3.3 LTS line, and depend on its `scala3-library_3`.

### Changed

- The case class adapter tells core, through `ObjectConstructionAdapter.requiresValue`, that each parameter of a case
  class's constructor that is not an `Option` needs a value, so `objectNullProbability` above 0 no longer leaves one
  null. Such a parameter, one with a semantic name such as `email` or `street` included, failed with "resolved to
  null" for some seeds; it now gets a generated value. A `var` that core fills after construction, and the fields of
  a Java class, may still be left null. No value that generated before changes, since each parameter this affects
  failed before: with a seed, only the parameters that the draw left null change, from a failure to a value, and the
  other members keep the values of their own streams; with a caller's own `Random` and no seed, which all members
  share, the members generated after such a parameter now take their values from where it left that stream. The
  null message no longer names
  `objectNullProbability` among its causes.
- The first release is 0.1.0, not 1.0.0: [VERSIONING.md](VERSIONING.md) describes what a 0.x release promises. The
  development line is `0.1.0-SNAPSHOT`.
- The public API check (`mimaReportBinaryIssues`) accepts the breaks that a major `N.0.0-SNAPSHOT` development line
  lists in `<module>/api/accepted-breaks-N.0.txt`, and before 1.0.0 those that a `0.N.0-SNAPSHOT` line lists in
  `<module>/api/accepted-breaks-0.N.txt`, one per line as the check prints it, so a 0.2.0 or a 2.0.0 release can make
  only the breaks of its plan. It fails on a break that the file does not list, on a listed break that no longer
  occurs, and on any accepted-breaks file of another line or of a patch line, a minor line from 1.0.0 or 0.0.0.
  `scripts/verify_api_compatibility_check.sh`, which the full gate runs, checks each of these cases against a baseline
  that it publishes in a temporary copy of the repository.
- The release workflow, `.github/workflows/release-maven-central.yml`, which the owner starts by hand on `main` with a
  version, publishes the three modules at that version to Maven Central through the Central Portal with
  sbt-ci-release 1.12.1, signed and with sources and Scaladoc jars, then tags the commit `v<version>` and creates the
  GitHub Release from the changelog. It first runs `scripts/verify_release_facts.sh`, which refuses a development
  core among other facts, and every CI job. `sbt -Drdg.releaseVersion=<version>` is the release build that it runs;
  every other build keeps `developmentVersion` and publishes into `.rdg-local-repo/` as before.

[Unreleased]: https://github.com/frikit/random-data-generator-scala/compare/v0.2.0...HEAD
[0.2.0]: https://github.com/frikit/random-data-generator-scala/compare/v0.1.0...v0.2.0
[0.1.0]: https://github.com/frikit/random-data-generator-scala/releases/tag/v0.1.0
