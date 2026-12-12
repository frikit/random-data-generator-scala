# random-data-generator-scala

[![tests + coverage](https://github.com/frikit/random-data-generator-scala/actions/workflows/continuous-integration-workflow.yml/badge.svg)](https://github.com/frikit/random-data-generator-scala/actions/workflows/continuous-integration-workflow.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-green.svg)](LICENSE)
[![docs](https://img.shields.io/badge/docs-frikit.github.io-blue.svg)](https://frikit.github.io/random-data-generator-core/scala/)

Documentation: the [Scala page](https://frikit.github.io/random-data-generator-core/scala/) of the family's site; the
limits of this version are listed below.

random-data-generator is a seeded, locale-aware random and fake-data generation toolkit for Java 17 and later. This
repository holds its Scala 3 integrations: a Scala API, which also lets object generation build case classes, and
ScalaTest and MUnit integrations that give each test a seed and report it on failure. The engine and its API live in
[random-data-generator-core](https://github.com/frikit/random-data-generator-core):

| Repository | What it adds |
|:---|:---|
| `random-data-generator-core` | Generators, object generation, schemas, provider hub, locale data |
| `random-data-generator-java` | JUnit, Jackson 3 and Spring Boot integrations |
| `random-data-generator-kotlin` | Kotlin DSL and Kotest extensions |
| `random-data-generator-scala` (this one) | Scala 3 API with ScalaTest and MUnit integrations |

These modules are new: kRandom, which random-data-generator continues, had no Scala module.

## Modules

| Module | Purpose |
|:---|:---|
| `scala` | `random-data-generator-scala_3`: `rdg[A]`, `rdgList[A](n)` and `rdgGenerator[A]` over a seeded `Rdg` session, syntax on core's `Generator`, and the construction adapter that builds case classes and case objects |
| `scalatest` | `random-data-generator-scalatest_3`: `RdgSuite`, a session per test of a synchronous ScalaTest suite, with the seed and replay commands printed on failure |
| `munit` | `random-data-generator-munit_3`: `RdgSuite` for MUnit's `FunSuite`, with the same contract |
| `examples/` | Standalone sbt and Mill consumers of the modules |
| `docs/` | Release and development documentation |

## Current status

- The latest released version is `0.1.0`; current repository development line: `0.2.0-SNAPSHOT`.
- Every published module is compiled with Scala 3.3 (the LTS line) for Java 17 (`-release 17`) and runs on Java 17
  or later; building the repository needs JDK 21 or later.
- The modules build against the random-data-generator-core release on Maven Central that `coreVersion` in
  [rdg.properties](rdg.properties) names, and their POMs depend on it.
- CI runs the tests on Java 17, Java 21 and Java 25, and the sbt and Mill examples.
- Published to Maven Central under `io.github.frikit`. The owner releases by hand with the release workflow, which
  publishes the three modules through the Central Portal ([release runbook](docs/release-runbook.md)).
- For releases after 0.1.0, verify a downloaded jar with
  `gh attestation verify --repo frikit/random-data-generator-scala <jar>`. 0.1.0 is checked by its GPG signature and
  the checksums that Maven Central serves ([verifying a release](docs/release-runbook.md#verifying-a-release)).

## Install

Module coordinates (group `io.github.frikit`):

| Artifact | Java module name |
|:---|:---|
| `io.github.frikit:random-data-generator-scala_3:0.1.0` | `io.github.frikit.rdg.scala` (automatic module) |
| `io.github.frikit:random-data-generator-scalatest_3:0.1.0` | `io.github.frikit.rdg.scalatest` (automatic module) |
| `io.github.frikit:random-data-generator-munit_3:0.1.0` | `io.github.frikit.rdg.munit` (automatic module) |

```scala
libraryDependencies ++= Seq(
  "io.github.frikit" %% "random-data-generator-scala" % "0.1.0" % Test,
  "io.github.frikit" %% "random-data-generator-scalatest" % "0.1.0" % Test, // or:
  "io.github.frikit" %% "random-data-generator-munit" % "0.1.0" % Test
)
```

Each module brings `random-data-generator-core`, at the version it is built with. The ScalaTest module brings
`scalatest-core` 3.2.20 and the MUnit module `munit` 1.3.6, the versions they are built and tested with. No bill of
materials covers these modules, so declare each module's version.

## Scala API

```scala
import io.github.frikit.rdg.generator.GeneratorConfig
import io.github.frikit.rdg.scaladsl.*

final case class Address(street: String, city: String)
final case class User(name: String, email: String, address: Option[Address], tags: List[String], country: String = "NL")

given Rdg = Rdg.seeded(42L)   // every call below draws from this session

val user = rdg[User]          // email is an email address; country keeps its default
val users = rdgList[User](10) // the next ten users of the same stream
val next = rdgGenerator[User] // the session's generator: sample, take(n), lazyList

// A field override, through core's configuration:
val ada: io.github.frikit.rdg.generator.Generator[String] = () => "Ada"
val config = GeneratorConfig.builder().seed(42L).objectOverride(classOf[User], "name", ada).build()
val named = rdg[User](using Rdg(config))
```

A session (`Rdg(config)`, `Rdg.seeded(seed)`, `Rdg.unseeded()`) holds a core `GeneratorConfig` and one core
`ObjectGenerator` per class, so repeated calls continue one stream and the same seed repeats the sequence. Without
a given `Rdg`, each call uses a new unseeded session. A session is not thread-safe.

With the module on the classpath, core's object generation builds a case class through its constructor, with core's
name semantics, constraints and overrides, and core's annotations such as `@Fake("email")` on the parameter or as
`@(Fake @field)("email")`; a case object is its one instance. `Option`, `List`, `Vector`, `Seq`, `Set`, `Map`,
`BigDecimal` and `BigInt` are generated through their Java counterparts. A generated `Set` and a
generated `Map` are insertion-ordered: they iterate in the order the seed gave their entries, in every JVM run, find
an entry by its hash code, and are serializable when their entries are. A default
parameter value, in any parameter list, is kept unless an override names the parameter or its type. A field override
gives a value of the parameter's declared Scala type, such as `Some("Ada")` for an `Option[String]`; a value of
another type fails and names the parameter. A type override for a Scala type, such as
`objectOverride(classOf[BigDecimal], generator)`, gives every value of that type: a parameter, and an element of an
`Option` or a collection. An override for the Java collection that such a parameter is generated as, such as
`java.util.List`, comes first, as in core: its elements become the declared Scala type.

## ScalaTest and MUnit

```scala
import io.github.frikit.rdg.scaladsl.*
import io.github.frikit.rdg.scalatest.RdgSuite // or io.github.frikit.rdg.munitsupport.RdgSuite with munit.FunSuite

class CheckoutSpec extends org.scalatest.funsuite.AnyFunSuite with RdgSuite {
  test("rejects a duplicate customer") {
    val user = rdg[User] // this test's session
    ...
  }
}
```

Each test gets its own session, seeded with the replay setting when one is set, else the suite's `rdgSeed` pin
(`override protected def rdgSeed = Some(42L)`), else a random seed. A failing test prints its seed and commands that
replay it:

```text
random-data-generator: test 'rejects a duplicate customer' of demo.CheckoutSpec failed with seed 8504434773308442864. Override rdgSeed with Some(8504434773308442864L) in the suite to pin it in source.
Replay with sbt: sbt 'testOnly demo.CheckoutSpec -- -t "rejects a duplicate customer" -Drdg.scalatest.seed=8504434773308442864'
Replay with Mill: mill app.test.testOnly 'demo.CheckoutSpec' -- -t "rejects a duplicate customer" -Drdg.scalatest.seed=8504434773308442864
```

The first line always starts with `random-data-generator: test '<test>' of <suite> failed with seed <seed>`; it goes
on with `, pinned by rdgSeed.` for the suite's pin and with `, set by <where>.` for a replay setting.

The replay setting is `rdg.scalatest.seed` (ScalaTest's config map, then the system property, then
`RDG_SCALATEST_SEED`) or `rdg.munit.seed` (the system property, then `RDG_MUNIT_SEED`). Both printed commands pass it
as a framework argument, which reaches a forked test JVM too, and select the failing test alone: ScalaTest by its
exact name (`-t`), MUnit by `"<suite>.<test>"`. MUnit's commands run the whole suite instead where that selector
could run another test, as for one of two tests of one name, which MUnit numbers by their order.

A test that did not fail is not reported: not a cancelled or a pending ScalaTest test, nor an MUnit test that an
assumption skips, also when a teardown after it fails. A test that passed is reported when a teardown after it
fails, since the teardown may have failed on the test's data: MUnit's `afterEach`, of the suite or of a fixture, and
in ScalaTest the `afterEach` of a `BeforeAndAfterEach` that comes before `RdgSuite`
(`with BeforeAndAfterEach with RdgSuite`).

A helper outside the suite, such as a fixture builder in an object, sees the test's session only if it takes one:
`def customer()(using Rdg): Customer = rdg[Customer]`. Without the `using` clause its `rdg` takes a new unseeded
session, so its values do not follow the test's seed and do not replay.

## Limits of this version

These shapes fail with a message that names the limit and the way out, unless the README says otherwise:

- **`rdg[A]` knows only the class of `A`.** `rdg[List[User]]`, `rdg[Option[User]]`, tuples and `Either` fail; use
  `rdgList[User](n)`.
- **`rdg[A]` is core's object generation.** A `String`, a number, a `java.time` value, a `UUID` or an array as `A`
  fails with a message that points to core's generators, with core's failure as its cause, unless a type override for
  it is registered; for single values use core's generators with the session's configuration, such as
  `Generators.ofEmail(session.config)`.
- **Recursive case classes.** A case class that contains itself, directly (`Loop(next: Loop)`), through an `Option`
  (`Chain(next: Option[Chain])`), a collection (`Tree(children: List[Tree])`) or an array (`Grid(cells: Array[Grid])`),
  or through another case class (`Department` and `Employee` that hold each other), fails with a message that names
  the class, the parameter and the cycle. A cycle through a class that is not a case class (a Java bean whose list
  holds the case class) core cuts itself where a type comes round again: a member of the bean whose type is being
  built is null, and a collection, array or `Optional` of it is empty, so `rdg[Keeper]`'s bean holds an empty list.
  Where the cycle comes back to the bean's type at a parameter of a case class, that parameter gets the null and
  fails with the null message, which names such a cycle. The
  cycles that the adapter refuses, core would cut the same way, where the class comes round again and not at
  `objectMaxDepth`: a `Tree` would have no children, a `Chain` one link, and a `Loop` would fail at the null, so a
  case class that contains itself would come out one level deep without a word. A default for the parameter
  (`children: List[Tree] = Nil`), which is kept, or a field override is the way out.
- **Primitive type arguments.** Scala erases `Option[Int]`, `List[Long]` or `Map[String, Double]` (and `Any`) to
  `Object` in the class file. Declare `Option[java.lang.Integer]`, or give the field an override. Compile-time types
  (a `Mirror`) are an open item before 1.0.
- **`Option` content loses its name semantics**: `email: Option[String]` gets a random string, not an email address.
  An `Option` parameter is empty as often as `objectOptionalEmptyProbability` says, which is 0 unless you set it, so
  it is a `Some` by default; the setting does not reach an `Option` inside a collection, which is a `Some` whatever
  it says. At either place an `Option` is `None` when core gives null for its content, as it does for a case class
  that would be nested deeper than `objectMaxDepth`. `objectNullProbability` never makes an `Option` `None`.
- **An opaque type is its underlying type** in the class file. `code: Code` over a `String` gets what a `String`
  parameter of that name gets, and the checks of the opaque type's constructor (`Code.apply`) are not run. Give the
  field an override where the type validates: `objectOverride(classOf[Coupon], "code", generator)`.
- **`scala.concurrent.duration.FiniteDuration` is not mapped.** Core builds it through its constructor from a random
  length and unit, which gives a duration without meaning or fails the constructor's range check. Declare a
  `java.time.Duration`, which core generates, or register a type override for `FiniteDuration`.
- **No generated nulls.** A null for a parameter that is not an `Option`, or for an element of a mapped collection,
  fails, whether an override or `objectMaxDepth` gave it; for an `Option`, as a parameter or inside a collection, it
  is `None`. `objectNullProbability` leaves no parameter null: the adapter tells core that every parameter that is
  not an `Option` needs a value, one with a semantic name such as `email` or `street` included, so core generates
  one where the probability drew null. It still reaches a `var` that core fills after construction and the fields of
  a Java class, which may hold null. Core gives null for a case class nested deeper than `objectMaxDepth` (5 levels
  by default); raise it for deeper case classes. Two values are yours and are passed as they are: a parameter's
  default, `= null` included, and what the value of a field override holds, such as a `List` with a null element.
- **Not supported:** generic case classes (`Box[T]`), also where the type parameter is inside a Java collection or
  an array (`Kennel[A <: Animal](pack: java.util.List[A])`), tuples and `Either` as parameters, Scala 3 `enum`s and
  their cases (an `enum` that extends `java.lang.Enum` is a JVM enum, which core generates as a parameter; for
  `rdg[MyEnum]`, of either kind, a type override that picks a case is the way out), case classes inside a class or trait (declare them at the top level or
  in an object), case classes with more than one constructor, and Scala collections other than `List`, `Vector`,
  `Seq`, `Set` and `Map` (immutable or `scala.collection`).
- **`BigDecimal` and `BigInt`** are mapped as a parameter and inside `Option`, `List`, `Vector`, `Seq`, `Set` and
  `Map`; elsewhere, as in `Array[BigDecimal]` or `java.util.List[BigDecimal]`, core fails with "requires one
  unambiguous declared constructor".
- **A `Set` or a `Map` never loses an entry in conversion.** Entries that core generated as distinct can be equal as
  Scala values: the Java decimals `1.0` and `1.00` are one Scala `BigDecimal`. Such a `Set`, or a `Map` with such
  keys, fails and names the parameter, since it would be smaller than its `@Size` or `collectionSize`. Only an
  override gives such values; core's own decimals keep one scale.
- **Later parameter lists** are generated like the first; a given instance is never looked up. A parameter of a
  concrete type, a primitive or an array is generated, `using` or not; one whose type is a trait or an abstract class
  fails with this module's message, or with core's "No generator is registered" when it is also a field (`using val`).
- **Sealed traits and abstract classes** are not generated on their own, because the JVM does not mark a Scala sealed
  trait and nothing else says which subclass to build. As a parameter's type one fails with core's "Unsupported type
  … No generator is registered" message, and as the root (`rdg[Payment]`) with this module's. Name the subclass to
  build (`objectSubtype(classOf[Payment], classOf[Card])`) or register a type override
  (`objectOverride(classOf[Payment], generator)`), which serve the root and a parameter alike, or generate one of
  its case classes. A failure to build the subclass that `objectSubtype` names, or of the override, is core's own.
- **A class that is not a case class** is built by core alone, so an `Option` or a Scala collection in it fails with
  core's "No generator is registered".
- **A case class declared inside a method** has its defaults generated, since its class file has no default getters.
- **A `var` in the body** that other code can set (public, `protected` or `private[scope]`) is core's: one that
  still holds `0`, `false` or `null` after construction is filled with a generated value, which `objectNullProbability`
  may make null where the type is not a primitive, and one that starts with any other value keeps it. A `private var` is the class's own state and keeps what the class gave it, so a value
  that the class memoizes there, such as a hash code, stays right. The same holds for the fields of a superclass: a
  Java bean property and a field that is not private are filled, a private field without a setter is not. A setter
  is an instance method `setName` (or the `name_=` of a `var`) that other code can call, with one parameter of the
  field's type; an interface may give it.
- **Two fields of one name**, in a case class and a superclass, fail when they need different treatment: one is
  its class's own state and the other a property (a superclass with a private `memo` and a case class with
  `var memo`), or both are private and one setter stands for both. Core tells the fields of an object apart by
  their names only, so it would fill both or neither; the failure names both classes. Rename one of the fields. A
  constructor parameter of a superclass field's name is not refused: the constructor sets the parameter, and the
  superclass's field keeps what its class gave it, since core fills no field of a parameter's name.
- **Scala 3 only**: classes compiled by Scala 2 have no parameter names and fail. No Scala 2.13 build.
- **Test integrations:** synchronous ScalaTest styles only (an async suite does not compile with `RdgSuite`); a
  ScalaTest suite with a fixture parameter (`FixtureAnyFunSuite` and the other `FixtureAny*` styles) has the session
  only when its `withFixture(test: OneArgTest)` runs the test as `withFixture(test.toNoArgTest(fixture))`, which is
  what passes it through `RdgSuite`, and not as `test(fixture)`; an
  MUnit test that returns a `Future` sees the session only in its synchronous part; no session outside a test (suite
  body, `beforeAll`, `beforeEach`, `afterEach`, `afterAll`; an MUnit `FunFixture`'s setup has it); the session is on
  the test's thread only, so in an `IO`, a `Future` or a thread the test starts `rdgSession` fails, and a session read
  on the test's thread is passed in (`val session = rdgSession`, then `rdg[A](using session)`); a seed only, no
  core recipe yet; a test name with a quote, backslash, `$` or backtick makes the replay command select the whole
  suite, and in MUnit's so does a character that cannot be seen, such as a tab, which MUnit's runner writes as an
  escape. MUnit's selector is a glob, in which a `*` of the test's name and each `$` of a nested suite's class name
  is a wildcard: its replay command runs the whole suite as well when the selector could match another test of the
  suite under a name MUnit's runner can give it (two tests of one name, a test named like the numbered form of
  another, `x-1`, or a wildcard that matches another test's name), and when the suite overrides `munitTests()`
  and replaces the tests it gets from `super`. In ScalaTest, the teardown of a trait that comes after `RdgSuite` in
  the `with` list runs out of its sight, so when it fails the suite aborts without the seed. The
  Mill line names the test module only when it runs under Mill with a plain module path (it reads Mill's
  sandbox directory, `out/<module>/<task>.dest/sandbox`).

## Build and verify locally

Ensure `java -version` reports Java 21+ before running the local checks.

```bash
./scripts/install_core.sh          # a development core into .rdg-local-repo/; no-op for a release
./scripts/pre_commit_check.sh      # the full gate; it runs install_core.sh too
./scripts/verify_examples_local.sh # the sbt and Mill examples against the locally published modules
```

The build takes the core release that `coreVersion` names from Maven Central, and `install_core.sh` does nothing.
When `coreVersion` is a development build, `install_core.sh` builds core from the sibling checkout
`../random-data-generator-core` when it has the commit, and from GitHub otherwise; it never changes that checkout and
never writes to `~/.m2`. `pre_commit_check.sh` runs
formatting and license headers, link and documentation-fact checks, compilation, the MiMa check and its self-test, tests with each
module's coverage floor, and the dependency checksums. See [CONTRIBUTING.md](CONTRIBUTING.md) and
[AGENTS.md](AGENTS.md).

## Versioning

These modules version on their own, and the first release was 0.1.0. Before 1.0.0, a minor release, such as 0.2.0, may
remove or change public API incompatibly and may change seeded output; the changelog lists each such change. A patch
release, such as 0.1.1, only fixes bugs. From 1.0.0 they follow Semantic Versioning: only a major release removes or
breaks public API, and minor and patch releases keep seeded output the same unless a fix restores a documented
contract. [VERSIONING.md](VERSIONING.md) defines the public API and the platform requirements; check the
[changelog](CHANGELOG.md) before upgrading.

## Getting help

- [GitHub Issues](https://github.com/frikit/random-data-generator-scala/issues) for bug reports and feature requests
  in these modules; [core's issues](https://github.com/frikit/random-data-generator-core/issues) for generators and
  object generation

## License

[MIT](LICENSE)
