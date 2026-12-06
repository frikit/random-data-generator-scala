# Versioning policy

random-data-generator-scala publishes `io.github.frikit:random-data-generator-scala_3`,
`io.github.frikit:random-data-generator-scalatest_3` and `io.github.frikit:random-data-generator-munit_3` with
`MAJOR.MINOR.PATCH` version numbers and follows [Semantic Versioning](https://semver.org/spec/v2.0.0.html) from its
first release, 1.0.0:

- A **major** release, such as 2.0.0, is the only kind that removes public API, changes it incompatibly, raises the
  minimum Java version or the Scala 3 minor version that the modules need, or moves the ScalaTest module to another
  ScalaTest minor line or the MUnit module to another MUnit major version, whose types are part of their API.
- A **minor** release, such as 1.1.0, adds features and keeps existing public API and behavior compatible.
- A **patch** release, such as 1.0.1, only fixes bugs.

Until 1.0.0 nothing is promised: the API and seeded output may change in any commit. These modules version on their
own, apart from [random-data-generator-core](https://github.com/frikit/random-data-generator-core): the 1.x line
depends on core 1.x.

The public API is:

- the public declarations in `io.github.frikit.rdg.scaladsl`, `io.github.frikit.rdg.scalatest` and
  `io.github.frikit.rdg.munitsupport`, including the class `RdgSyntax$package` that holds `rdg`, `rdgList`,
  `rdgGenerator` and the `Generator` syntax, so code compiled against a release keeps working with every later
  release of its major line. Declarations marked `private[scaladsl]`, `private[scalatest]` or
  `private[munitsupport]`, such as `ScalaCaseClassAdapter`, are public on the JVM but not API, and no module calls
  such a declaration of another one, so each module works with every later release of the others in its major line;
- the replay settings `rdg.scalatest.seed` and `rdg.munit.seed`, their variables `RDG_SCALATEST_SEED` and
  `RDG_MUNIT_SEED`, and the start of the first line of the failure report, `random-data-generator: test '<test>' of
  <suite> failed with seed <seed>`, whether the seed was random, the suite's pin or a replay setting;
- the automatic module names of the three jars, `io.github.frikit.rdg.scala`, `io.github.frikit.rdg.scalatest` and
  `io.github.frikit.rdg.munit`.

An incompatible change includes one that keeps every JVM signature but stops Scala source from compiling, such as a
changed default argument or `given`.

Public API is deprecated in a minor release before a major release removes it: the deprecation names its
replacement, and the [changelog](CHANGELOG.md) lists it. Only the latest release is maintained, and fixes are not
backported to earlier ones.

No stable release exists yet; the first will be `1.0.0`.
The repository development line is `1.0.0-SNAPSHOT`.

## Determinism

The values come from core, so its
[determinism contract](https://github.com/frikit/random-data-generator-core/blob/main/VERSIONING.md#determinism)
applies: within a release, the same seed and configuration always produce the same output. These modules draw no
values of their own. A session hands core its configuration unchanged; the case class adapter decides which
parameters core generates and which keep their defaults; the test integrations seed each test's session with the
replay setting, the suite's pin or a random seed. A minor or patch release of these modules keeps all three, so a
seeded test changes values only when it moves to a core release that changes them.

## Platform requirements

| Module | Requirement |
|:---|:---|
| All modules | Java 17 or later |
| All modules | Scala 3.3 or later: compiled with Scala 3.3.9, the LTS line, which newer Scala 3 compilers read |
| `random-data-generator-scalatest_3` | ScalaTest 3.2, at the `scalatest-core` version that the module depends on or later |
| `random-data-generator-munit_3` | MUnit 1, at the `munit` version that the module depends on or later |

Every module runs on Java 17, and every release of a major line keeps it there: the build compiles each module with
`-release 17`, and CI runs its tests on Java 17. Building random-data-generator-scala itself needs JDK 21 or later.

## Where to look

- [CHANGELOG.md](CHANGELOG.md) — per-release notes (Keep a Changelog format).
- [GitHub Releases](https://github.com/frikit/random-data-generator-scala/releases) and
  [Maven Central](https://central.sonatype.com/namespace/io.github.frikit) — published versions.
