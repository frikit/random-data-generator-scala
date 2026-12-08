# Versioning policy

random-data-generator-scala publishes `io.github.frikit:random-data-generator-scala_3`,
`io.github.frikit:random-data-generator-scalatest_3` and `io.github.frikit:random-data-generator-munit_3` with
`MAJOR.MINOR.PATCH` version numbers. The first release is 0.1.0.

Before 1.0.0:

- A **minor** release, such as 0.2.0, may remove or change public API incompatibly and may change seeded output, as
  a major release may from 1.0.0; the [changelog](CHANGELOG.md) lists each such change.
- A **patch** release, such as 0.1.1, only fixes bugs.

From 1.0.0, these modules follow [Semantic Versioning](https://semver.org/spec/v2.0.0.html):

- A **major** release, such as 2.0.0, is the only kind that removes public API, changes it incompatibly, raises the
  minimum Java version or the Scala 3 minor version that the modules need, or moves the ScalaTest module to another
  ScalaTest minor line or the MUnit module to another MUnit major version, whose types are part of their API.
- A **minor** release, such as 1.1.0, adds features and keeps existing public API and behavior compatible.
- A **patch** release, such as 1.0.1, only fixes bugs.

A promise below for a major line holds from 1.0.0; before 1.0.0 it holds for a `0.N` line, such as 0.1.0, 0.1.1 and
the other 0.1 releases. Before the first release, the development line can still change in any commit. These modules
version on their own, apart from [random-data-generator-core](https://github.com/frikit/random-data-generator-core):
each release depends on the core version that its POM names.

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

From 1.0.0, public API is deprecated in a minor release before a major release removes it: the deprecation names its
replacement, and the [changelog](CHANGELOG.md) lists it. Before 1.0.0 a minor release may remove it; the changelog
lists the removal and what to move to. Only the latest release is maintained, and fixes are not backported to
earlier ones.

No version is released yet; the first release will be `0.1.0`.
The repository development line is `0.1.0-SNAPSHOT`.

## Determinism

The values come from core, so its
[determinism contract](https://github.com/frikit/random-data-generator-core/blob/main/VERSIONING.md#determinism)
applies: within a release, the same seed and configuration always produce the same output. These modules draw no
values of their own. A session hands core its configuration unchanged; the case class adapter decides which
parameters core generates and which keep their defaults; the test integrations seed each test's session with the
replay setting, the suite's pin or a random seed. A patch release of these modules keeps all three, and from 1.0.0 so
does a minor release, unless a fix restores a documented contract, so a seeded test changes values only when it moves
to a core release that changes them. Before 1.0.0 a minor release may change them, and the changelog lists each such
change.

## Platform requirements

| Module | Requirement |
|:---|:---|
| All modules | Java 17 or later |
| All modules | Scala 3.3 or later: compiled with Scala 3.3.9, the LTS line, which newer Scala 3 compilers read |
| `random-data-generator-scalatest_3` | ScalaTest 3.2, at the `scalatest-core` version that the module depends on or later |
| `random-data-generator-munit_3` | MUnit 1, at the `munit` version that the module depends on or later |

Every module runs on Java 17, and every release of a major line (a `0.N` line before 1.0.0) keeps it there: the
build compiles each module with `-release 17`, and CI runs its tests on Java 17. Building random-data-generator-scala itself needs JDK 21 or later.

## Where to look

- [CHANGELOG.md](CHANGELOG.md) — per-release notes (Keep a Changelog format).
- [GitHub Releases](https://github.com/frikit/random-data-generator-scala/releases) and
  [Maven Central](https://central.sonatype.com/namespace/io.github.frikit) — published versions.
