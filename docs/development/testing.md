# Testing and the gate

How these modules are tested, what `scripts/pre_commit_check.sh` runs, and what to do when a step fails. The rules
are in [CONTRIBUTING.md](../../CONTRIBUTING.md#code-quality-gates); the build files are the source of truth for their
values.

## Test sets

| Where | Framework | Runs | Purpose |
| --- | --- | --- | --- |
| `scala/src/test` | MUnit (Scala), eight Java fixtures | `sbt scala/test` | Sessions, the `Generator` syntax, the adapter, its limits, and pinned seeded values. |
| `scalatest/src/test` | ScalaTest `AnyFunSuite` | `sbt scalatest/test` | `RdgSuite` for ScalaTest: seed precedence, the report and which tests get one, replay, the session per test, and the seed contract. |
| `munit/src/test` | MUnit | `sbt munit/test` | `RdgSuite` for MUnit, the same contract, failed `Future`s, skipped tests and failed teardowns. |
| `examples/` | each project's own | `scripts/verify_examples_local.sh` | Standalone sbt and Mill consumers against the modules published into `.rdg-local-repo/`, and one run of each printed replay command. |

The test integrations are tested by running fixture suites inside a test: ScalaTest fixtures through `Suite.run`
(they carry `@DoNotDiscover`), MUnit fixtures through `MUnitRunner` (the `munit` project leaves suites whose name ends
in `Fixture` out of `test`). The fixtures replace the report sink, the system properties and the environment through
`private[...]` seams, so no test changes the JVM's global state. **jqwik is forbidden.** Test classes end in `Test`.

## Which Java the tests run on

The modules run on Java 17 or later. sbt runs the tests in its own JVM, so `sbt -java-home <JDK> test` runs them on
that JDK. CI does that on Java 17, 21 and 25; locally the gate uses the JDK that runs sbt.

## Coverage

- scoverage instruments each module and measures statements, its counterpart of lines, and branches. `build.sbt`
  sets `coverageMinimumStmtTotal` and `coverageMinimumBranchTotal` per module, from the first measurement rounded
  down to two decimals, and `coverageFailOnMinimum` makes `coverageReport` fail under them. Raise a floor when you
  add tests; never lower one. Reach a floor with tests through behaviour, not by excluding code.
- The `scala` module is at 100% of both. The two test modules miss one statement each: the default `rdgReport`,
  which writes to `System.err`, since the tests replace it; the examples run it.
- `coverage` leaves instrumented classes in `target/`; `scripts/verify_examples_local.sh` publishes after `clean`.

## Tests and the pinned core

Every test runs against core at `coreVersion` (`rdg.properties`). After you move the pin, as
[moving the pinned core](dependency-reproducibility.md#moving-the-pinned-core) describes, run the full gate and read
each failure against core's changelog:

- `RdgSessionTest` compares the API with core; both sides move together, so it should still pass.
- `SeededOutputPinTest` pins literal values, `CollectionConversionTest` the enum order that seed 5 gives, and
  `CaseClassAdapterTest` the values that seed 3 gives under `objectNullProbability(1.0)`; they fail when core
  changes values. Follow core's changelog, and get the change approved before updating the pins.
- `AdapterLimitsTest` checks core's message for a sealed trait ("Unsupported type at …", "No generator is
  registered"); it fails when core rewords it. The messages for a root that core cannot construct depend on the
  context of core's failure naming the root as its `ownerType`, with a category other than `CUSTOM_GENERATOR`; the
  same test fails when core changes that.

## Test patterns to reuse

| Pattern | Example | Use it when |
| --- | --- | --- |
| Equivalence with core | `RdgSessionTest` | You touch `Rdg` or the top-level functions. |
| Pinned values | `SeededOutputPinTest` | You touch anything that decides values. |
| Construction contract | `CaseClassAdapterTest` | You touch which parameters the adapter generates, keeps at their default or converts, or which element carries their annotations. |
| Collection conversion | `CollectionConversionTest` | You touch how a Java collection becomes a Scala one: its order, its class and its size. |
| Class shapes | `CaseClassShapesTest` | You touch lazy vals, nulls, nesting depth, later parameter lists, body vars and private state, enums or the override type check. |
| Recursion | `RecursionTest` | You touch how the adapter refuses a case class that contains itself; it runs 300 seeds of each shape under a time limit. |
| Limits | `AdapterLimitsTest`, `AdapterEdgeCasesTest` | You add or change a limit's message. |
| Generator syntax | `GeneratorSyntaxTest` | You touch the extension methods. |
| Seed contract | `RdgTestSeedsTest` (both test modules) | You touch the precedence, the report or the quoting; change both modules' `RdgTestSeeds` together. |
| Replay end to end | `RdgSuiteTest` (both test modules), `ReplayExampleTest` (both examples) | You touch the seed or the replay commands. |

## The gate

`./scripts/pre_commit_check.sh` needs `JAVA_HOME` set to a JDK 21 or later. In order, it:

1. checks the JDK (`scripts/require_java21.sh`);
2. runs `scripts/install_core.sh`, which does nothing for a core release, and for a development build of core
   installs `coreRevision` into `.rdg-local-repo/` unless it already holds it;
3. **rewrites** formatting and license headers (`scalafmtAll`, `scalafmtSbt`, `headerCreateAll`), then checks them;
4. checks Markdown links (`verify_markdown_links.sh`) and documentation facts (`verify_documentation_facts.sh`);
5. cleans, compiles main and test code, and runs MiMa (`mimaReportBinaryIssues`), which subtracts the breaks that the
   accepted-breaks file of the development line lists;
6. runs the self-test of that check (`verify_api_compatibility_check.sh`): in a temporary copy of the repository,
   against a baseline that it publishes there, an unchanged API passes, a removed class and method fail, and the
   accepted-breaks files of `0.N`, major, patch and minor lines pass or fail as the
   [release runbook](../release-runbook.md#accepted-breaks) says;
7. runs every test with coverage and `coverageReport`, which fails a module under its floor, and prints the coverage
   table;
8. verifies the dependency checksums (`verify_dependency_checksums.sh`).

`--fast` skips the `clean`, the self-test of the MiMa check and the checksums. Use it while iterating; run the full
gate before every commit. The gate does not run the examples; `scripts/verify_examples_local.sh` does.

CI (`.github/workflows/continuous-integration-workflow.yml`) runs the same checks split into jobs, each with an empty
coursier cache: on Java 21 the documentation, formatting, compilation and MiMa checks and the self-test of the MiMa
check; on Java 17, 21 and 25 the
tests with coverage and the dependency checksums; and the examples with sbt and a checksum-verified Mill.

## When the gate fails

| Step | Usual cause | Fix |
| --- | --- | --- |
| JDK check | `JAVA_HOME` is not JDK 21+ | Point `JAVA_HOME` at a JDK 21 or later. |
| Core install | `coreVersion` is not `<X.Y.Z>-dev.` plus the first 12 characters of `coreRevision`, such as `0.2.0-dev.<sha12>`, the commit is not on core's `main`, or core's own build failed | Fix the two properties together; push the core commit to core's `main` first. |
| sbt stops at load: `.rdg-local-repo has no random-data-generator-core` | The core jar is missing or was put there some other way | Run `./scripts/install_core.sh`; `RDG_CORE_REINSTALL=1` rebuilds it. |
| Formatting or headers | Unformatted code, or a new file without the header | The gate already rewrote it; review and commit the result. |
| Markdown links | A relative link to a file that does not exist | Fix the path. Anchors are not checked, so check them by eye. |
| Documentation facts | A fact in `rdg.properties` or `build.sbt` no longer matches the docs or the examples, or a guide names a path or test class that does not exist | Update the fact and every file the message names together. |
| Compilation | Java 18+ API, Scala newer than 3.3, a warning (`-Werror`), or a core API that changed with the pin | Use Java 17 API and Scala 3.3; follow core's changelog. |
| MiMa | A removed or changed public member, once a baseline exists; an accepted-breaks entry that no break matches; an accepted-breaks file that the development line may not have | Restore it, or follow [removing or changing API](determinism-and-compatibility.md#removing-or-changing-api); delete the entry or the file that the message names. |
| MiMa self-test | The check no longer accepts or rejects what the [release runbook](../release-runbook.md#accepted-breaks) says, or the baseline did not publish | Read the case that the script names and the sbt output it prints; fix `project/AcceptedBreaks.scala` or the `mimaReportBinaryIssues` setting in `build.sbt`. |
| Tests | A behaviour change, or a value that moved | A moved value is a finding: see [determinism](determinism-and-compatibility.md). |
| Coverage | A module under its statement or branch floor | Test the new code through behaviour; remove code that no input can reach. |
| Dependency checksums | A new, changed or no longer resolved jar | See [dependency reproducibility](dependency-reproducibility.md#updating-the-checksums). |
| Examples: Mill | `mill` is not on the path while `RDG_REQUIRE_MILL` is `true` | Install the Mill version that `examples/scala-mill/build.mill` names. |
