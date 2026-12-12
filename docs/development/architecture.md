# Architecture

A map of the code for contributors who are about to change it. It names the types that matter and where they live,
so you can find the closest existing example before you write anything. Paths are relative to the repository root.

## Modules

| sbt project | Artifact | Package | JPMS name |
| --- | --- | --- | --- |
| `scala` | `random-data-generator-scala_3` | `io.github.frikit.rdg.scaladsl` | `io.github.frikit.rdg.scala` |
| `scalatest` | `random-data-generator-scalatest_3` | `io.github.frikit.rdg.scalatest` | `io.github.frikit.rdg.scalatest` |
| `munit` | `random-data-generator-munit_3` | `io.github.frikit.rdg.munitsupport` | `io.github.frikit.rdg.munit` |

The published modules are listed in `publishedModules` in `rdg.properties`, which the gate's coverage table and the
documentation checks read. Adding a published module needs the owner's approval.

The packages are not named after the modules on purpose: a package `io.github.frikit.rdg.scala` would shadow the root
`scala` package wherever `io.github.frikit.rdg` is opened (`import io.github.frikit.rdg.*`), and
`io.github.frikit.rdg.munit` would shadow the root `munit` package the same way. ScalaTest's root package is `org`,
so `scalatest` is safe. No module has a `module-info`; `build.sbt` sets each jar's `Automatic-Module-Name`.

## How the modules are compiled

`build.sbt` gives all three modules the same settings (`moduleSettings`):

- **Scala 3.3 LTS** (`ThisBuild / scalaVersion`), the line that every newer Scala 3 compiler reads.
- **Java 17.** `scalacOptions` has `-release 17` and `javacOptions` `--release 17`, read from `javaMinimumVersion`
  in `rdg.properties`, so a build on Java 21 or 25 cannot link a newer JDK API. `-Werror` turns warnings into errors.
- **The license header** of `LICENSE_HEADER` (sbt-header), scalafmt (`.scalafmt.conf`), the scoverage floors, and
  MiMa against `apiBaselineVersion` (no comparison while it is empty), whose `mimaReportBinaryIssues` compares the
  breaks with the module's accepted-breaks file (`project/AcceptedBreaks.scala`).

sbt takes dependencies from Maven Central and from `.rdg-local-repo/` only (`ThisBuild / externalResolvers`). Core
is the release on Maven Central that `coreVersion` names; when `coreVersion` is a development build instead,
`project/RdgBuild.scala` refuses at load a core that `scripts/install_core.sh` did not build; see
[dependency reproducibility](dependency-reproducibility.md).

The modules' version is `developmentVersion` from `rdg.properties`, and `publish` writes them into `.rdg-local-repo/`
for the examples. A release build, `sbt -Drdg.releaseVersion=<version>`, gives them the version that
`developmentVersion` prepares and publishes into sbt's staging directory for the Central Portal; the release workflow
runs it (see the [release runbook](../release-runbook.md#the-release-build)).

## How the modules use core

The `scala` module depends on `random-data-generator-core` at `coreVersion`, and the other two on the `scala` module,
so users receive core with any of them. They call only the packages that core exports, never
`io.github.frikit.rdg.internal`. What a module needs from core that core does not offer is a change to core first.

Core has no Scala dependency. What object generation needs to know about Scala classes, it gets through its
`ObjectConstructionAdapter` service interface, which the `scala` module implements.

## scala

`scala/src/main/scala/io/github/frikit/rdg/scaladsl/`:

- **`Rdg.scala`**: the session. `Rdg` holds a `GeneratorConfig` and a `HashMap` from class to `ObjectGenerator`,
  created on first use, so every call with one session continues the stream of its class. Its companion builds it:
  `Rdg(config)`, `Rdg.seeded(Long)`, `Rdg.seeded(String)` (core's text seed) and `Rdg.unseeded()`
  (`GeneratorConfig.defaults()`). `objectGenerator` first asks `ScalaLimits.rootProblem` whether the class is one that
  a `ClassTag` cannot describe (a Scala collection, `Option`, `Either`, a tuple).
- **`RdgSyntax.scala`**: the top-level `rdg[A]`, `rdgList[A](n)` and `rdgGenerator[A]`, each
  `(using session: Rdg = Rdg.unseeded())(using ClassTag[A])`, and the extension methods `sample`, `take(n)` and
  `lazyList` on core's `Generator`. They compile to the class `RdgSyntax$package`, so the file name is binary API.
  None is `inline`, so MiMa sees them. `rdg` and `rdgList` turn core's failure for a root that core does not build (a
  primitive, an array, a `java.*` or `javax.*` class) into a message that points to core's generators, and its
  failure to construct a Scala 3 enum, a trait, an abstract class or a JVM enum as the root into one that names a
  type override (and `objectSubtype` for a trait or an abstract class). Only a failure whose context
  (`ObjectGenerationException.getContext`) has the root as its `ownerType` and is not a `CUSTOM_GENERATOR` one is
  explained: a type override that fails, and a subclass that `objectSubtype` names and core cannot construct,
  keep core's message.
- **`ScalaCaseClassAdapter.scala`**: the `ObjectConstructionAdapter` that core finds through `ServiceLoader`,
  registered in
  `scala/src/main/resources/META-INF/services/io.github.frikit.rdg.generator.object.ObjectConstructionAdapter`. It is
  `private[scaladsl]` for Scala callers and public on the JVM, so `ServiceLoader` can create it. Being a service, it
  serves all object generation on the classpath, not only `rdg[A]`.
  - **`supports`** claims a concrete `scala.Product` outside the `scala.` packages, so not `Some`, `::` or the tuples.
    The Kotlin adapter claims only classes with Kotlin metadata, so both can share a classpath.
  - **`construct`** returns a case object's `MODULE$`. Otherwise it fails for a Scala 3 enum case, a class with more
    than one constructor, a constructor without parameter names (`Parameter.isNamePresent`) or one that takes
    `$outer`; names each `lazy val` holder field of the class and its superclasses (a name with `$lzy`, such as
    `name$lzy1`, or with `bitmap$`, such as the `namebitmap$1` of a `@threadUnsafe lazy val`) to
    `context.isExcluded`, so core does not fill it after construction; names each private field that no setter
    writes (`isOwnState`: no instance method `name_=` or `setName` that other code can call, with one parameter
    that takes the field's type, in the class, its superclasses or its interfaces; or an expanded name with `$$`)
    the same way, since it is the class's own state; fails (`ScalaLimits.sameName`) for two fields of one name,
    neither final nor of a parameter's name, of which one is own state and the other is not, or which are both
    private and settable, because core's `constructorMembers` is a set of names and has one answer for both; and
    resolves each parameter by
    `Parameter.getName`, never by field order, in order, because the default getter of a later parameter list takes
    the earlier arguments. An excluded parameter takes its default, else `None` for an `Option`, else fails. A
    parameter for which `context.hasExplicitOverride(name, rawType)` is true, as in the Kotlin adapter, is generated
    with its Scala type, and the override's value must be an instance of it. A parameter with a default
    (`$lessinit$greater$default$N`, a static method of the class) keeps it, unless an override targets the Java type
    it is generated as. Any other parameter goes through `ScalaTypes.mapping` and `context.generate`.
  - **The annotated element** is the `Parameter`, which core reads with the field of its name for constraints and
    `@Randomizer`; but when only that field carries a generation annotation (`jakarta.validation.*` or core's
    `io.github.frikit.rdg.generator.object.*`), the field, because core reads `@Fake` on the element only. So
    `@Fake("email")` on the parameter and `@(Fake @field)("email")` both work, as the Kotlin adapter chooses.
  - **`ScalaTypes`** maps `Option` to `java.util.Optional`, `List`, `Seq` and `Vector` to `java.util.List`, `Set` to
    `java.util.Set`, `Map` to `java.util.Map`, `BigDecimal` and `BigInt` to the Java numbers, and converts core's
    value back: a `Set` to an `OrderedSet` and a `Map` to an `OrderedMap` (this module's insertion-ordered,
    hash-indexed and serializable set and map), which keep core's order. A class with a type
    override (`Site.overridden`) is passed to core as it is, at any depth, so the override gives its elements too. A
    converted `Set` or `Map` with fewer entries than core generated fails (`ScalaLimits.lostEntries`). A type argument
    recorded as `Object` (a primitive or `Any`), a type variable, also inside a type that goes to core as it is, such
    as a `java.util.List[A]` or an `Array[A]`, a tuple, an `Either`, a Scala 3 enum that is not a JVM enum, an
    unmapped Scala collection and a generic case class fail. `JavaParameterizedType` is the `ParameterizedType` it
    builds, equal to the JDK's reflected type of the same structure.
  - **Recursion.** `ScalaCaseClassAdapter.building` holds, per thread, the case classes the adapter is constructing
    (core builds nested values on the caller's thread). Before core is asked for a parameter, `ScalaTypes.classesIn`
    lists every class its type names; if one is being built, the parameter fails with `ScalaLimits.recursive`, which
    names the class, the parameter, the path and the cycle. An exclusion, an override or a kept default comes first,
    so they are the way out. Core would otherwise cut the cycle where the class comes round again, with null or an
    empty collection, so the value would stop one level down.
  - **Nulls.** `requiresValue` tells core that a parameter of the only constructor whose type is not `Option` needs
    a value, so `objectNullProbability` leaves none null; core asks every adapter after the draw has come up null,
    with the constructed class as `ownerType` for a parameter and the declaring class for a field, and the adapter
    answers `false` for a field, a class it does not support and an `Option`. The parameter names are read once per
    class (`requiredParameters`, a `ClassValue`). A null for a parameter that is not an `Option`, or for an element
    of a collection, fails, and the message names `objectMaxDepth` (core gives null past it for a case class nested
    that deep), an override and a cycle that core cuts; a null `Optional`, and a null that an override gives for an
    `Option` parameter, is `None`. A kept default and the content of a field override's value are not checked: they are the caller's. A
    constructor that throws is reported with the class.
- **`OrderedSet.scala`, `OrderedMap.scala`**: the `Set` and the `Map` that a generated one is, private to the
  package: insertion-ordered, hash-indexed and serializable, each over a `VectorMap`.
- **`ScalaLimits.scala`**: every limit's message, each naming the parameter, the limit and the way out.

Nothing in this module is `private[rdg]`: what is not public API is `private[scaladsl]`, so the compiler stops the
test modules from calling it. The three artifacts are versioned apart, and a user can run a later `scala` module with
an earlier test module, so a test module may call only what MiMa checks, which is the session type `Rdg`.
`RdgSuiteTest` of each test module reads the module's class files and fails when they name anything else of this
package.

## scalatest

`scalatest/src/main/scala/io/github/frikit/rdg/scalatest/RdgSuite.scala`: `trait RdgSuite extends TestSuiteMixin`
with the self-type `TestSuite`, so only synchronous suites can mix it in. `withFixture(NoArgTest)` resolves the seed
(config map entry, system property, environment variable, then `rdgSeed`, then random), runs the test with
`Rdg.seeded(seed)` set in a plain `ThreadLocal` and restored after it, and reports a `Failed` outcome, or an
exception that a fixture below it throws, on `System.err`; a `TestCanceledException` and a `TestPendingException`
are not failures. `runTest` reports the seed of a test that did not fail when the status of `super.runTest` holds an
exception that no event reported, or when it throws: that is a teardown, such as the `afterEach` of a
`BeforeAndAfterEach` that comes before `RdgSuite`, which ScalaTest turns into an aborted suite. `withFixture` leaves
the seed in `rdgUnreported` for it after a test that succeeded only, not after a cancelled or a pending one,
returned as an outcome or thrown, and a report clears it, so a test is reported once. `rdgSession` reads the running test's session and fails outside a test and on any other
thread; the session must not be inheritable, or a worker thread a test starts would keep it for later tests (see
[determinism](determinism-and-compatibility.md#how-the-test-integrations-seed-a-test));
`protected inline given rdgGivenSession: Rdg = rdgSession` makes it the given `Rdg` of the suite, read anew at every
use. The `private[scalatest]` members `rdgReport`, `rdgSystemProperty` and `rdgEnvironment` are seams for the tests.

A `FixtureAny*` suite is a `TestSuite` too, so it compiles with the trait; its tests reach `withFixture(NoArgTest)`,
and so the session, only when the suite's `withFixture(OneArgTest)` calls `withFixture(test.toNoArgTest(fixture))`.

`RdgTestSeeds.scala`, beside it and `private[scalatest]`, is the seed contract: the seed precedence (`resolve`), the
failure report, the quoting of a test name, and the Mill test module that runs the JVM. The MUnit module has the same
object in its own package; keep the two the same, and change both when you change one.

## munit

`munit/src/main/scala/io/github/frikit/rdg/munitsupport/RdgSuite.scala`: `trait RdgSuite extends munit.FunSuite`. It
appends a `TestTransform` to `munitTestTransforms` that resolves the seed (system property, environment variable,
`rdgSeed`, random) and runs the test body with the session in the same plain `ThreadLocal`. The report is made in
`munitTests()`, which gives the tests that MUnit's runner runs: there a test's body is what the suite's own test
transforms, which come after `RdgSuite`'s, have left of it. A failed test is reported, a failed `Future` included,
but not one that an assumption skips (`munit.Exceptions.rootCause`, as MUnit's runner reads it). MUnit runs
`afterEach` in what it chains to the body's `Future` and no hook of the suite learns how that went, so that body
returns a `WatchedFuture`: it is the body's `Future`, and it calls back with the failure of the two `Future`s that
MUnit's runner derives from it (`MUnitRunner.runTestBody`: the body's outcome, then the teardown's). The first
failure decides, so a test is reported once, with the seed that the transform left for the running test
(`rdgStarted`, one place for the suite, since MUnit runs a suite's tests one after the other and a transform may
run the body on another thread); a test that failed before its session existed has none. If a later MUnit chained
the teardown otherwise, the teardown's report would be lost and `RdgSuiteTest` would fail. The replay commands
select the test by the name that MUnit's runner gives it, which is not always the test's own: the runner escapes a
character that cannot be seen and numbers the later tests of one name, by an order that only it knows (a subclass
may reorder `munitTests()`). So `selector` gives one only where it is certain: `munitTests()` returns the same
reporting test at every call, the failing one is looked up by identity among the tests the suite gives now, and
the selector's glob must match no name that the runner could give another of them (`runnerName` asks a
`MUnitRunner` of a one-test suite for a test's name without a number). Else, or where the quotes cannot hold the
name, the commands run the whole suite. MUnit runs a synchronous body on the calling thread (its
execution context is parasitic), so the session is visible there. Its `inline given` and seams are those of the
ScalaTest trait, and its `RdgTestSeeds.scala`, `private[munitsupport]`, is the ScalaTest module's.

## Things that surprise newcomers

- Core alone already builds a plain case class through its constructor, because Scala 3 writes parameter names; the
  adapter exists for `Option`, the Scala collections and numbers, case objects, `lazy val`s, defaults and the limits.
- `rdg[A]` without a given `Rdg` is unseeded: every call gives other values.
- Two sessions with one seed give the same values; one session called twice gives two values. A plain `given Rdg =
  ...` in a class is evaluated once, which is why the test integrations use an `inline given`.
- `Option[Int]` is `Option<Object>` in the class file, so the adapter cannot know what to generate.
- The content of an `Option` is generated under the name `value`, so it has no name semantics.
- Core fills a `var` of the body that still holds `0`, `false` or `null` after construction, as it does for any
  settable field; that is why each `lazy val` holder and bitmap must be named to the context, and each `private
  var`: every `var`'s field is private in the class file, so what tells a `var` that other code sets from the
  class's own state is the setter `name_=`.
- `objectMaxDepth` does not stop a case class that contains itself: core cuts that cycle where the class comes round
  again, whatever the depth, leaving the member null and a collection, array or `Optional` of it empty. Built that
  way, a `Tree` with `List[Tree]` children has no children, a `Chain` one link and a `Loop` a null, which fails. The
  core this module was first written against reused instances it had already built instead, which gave `Tree`s of
  up to 54 million nodes from about a dozen instances. Either way the value is not what a recursive case class
  means, which is why the adapter refuses recursion (`RecursionTest`). It refuses a parameter whose type names a case class
  that is being built, at any depth of type arguments and array components. A cycle through a class that core builds
  itself, such as a Java bean, it cannot see from the parameter's type: core cuts it where a type comes round again,
  with null for a member and an empty collection, array or `Optional`, and where that null reaches a parameter of a
  case class the null message names that cause. The case classes being built are kept per thread; `rdg`, `rdgList`, `sample`, `take` and
  `lazyList` each start with an empty list and restore the outer one (`rootGeneration`), and so does a case class
  that core builds as a root value (depth 0), so a field override that generates a value while another is being
  built is not refused for the outer value's classes. An override that calls core's `ObjectGenerator` directly for a
  root that is not a case class is the case the adapter cannot tell from a nested bean. `objectMaxDepth` does stop a case class nested deeper than it without recursion, with null.
- The replay command's MUnit selector is `"<suite>.<test>"`: MUnit's glob has to match all of `<suite>.<test>`, so
  `"*.<test>"` would also take a test whose name ends with a dot and this name. A `$` of the suite's class name is
  written as `*`, since the command's quotes cannot hold it. ScalaTest's is `-t "<test>"`, the
  exact name; `-z` takes every test whose name holds the text. `RdgSuiteTest` of each module runs the printed
  selector through the framework's own runner.
