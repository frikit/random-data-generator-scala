# random-data-generator-scala examples

This folder contains test-based consumer builds of the three modules that this repository publishes,
`io.github.frikit:random-data-generator-scala_3`, `random-data-generator-scalatest_3` and
`random-data-generator-munit_3`, with core.

Default example version: `0.3.0-SNAPSHOT`

Each example names two versions, since core and these modules version on their own. It reads these modules, and a
development build of core, from the repository's own Maven repository `.rdg-local-repo/`, and everything else, a core
release included, from Maven Central; neither Maven local nor Ivy local takes part:

| Setting | Default | System property | Environment |
| --- | --- | --- | --- |
| These modules | `developmentVersion` | `-Drdg.version=<version>` | `RDG_VERSION` |
| Core | `coreVersion` | `-Drdg.core.version=<version>` | `RDG_CORE_VERSION` |
| The local repository | `../../.rdg-local-repo` | `-Drdg.local.repo=<directory>` | `RDG_LOCAL_REPO` |

The defaults are those of `rdg.properties`, and `scripts/verify_documentation_facts.sh` checks them. The Mill build
reads them as task inputs, so they take effect with and without the Mill daemon.

`./scripts/verify_examples_local.sh`:

- verifies Java 21+ and runs `scripts/install_core.sh`, which does nothing for a core release and installs a
  development build of core into `.rdg-local-repo/`
- publishes these modules into `.rdg-local-repo/` after `clean`, so no coverage instrumentation is published
- runs the sbt example, then its failing demo suite once, and the sbt replay command that the failure printed
- runs the Mill example when `mill` is on the path, then its demo suite and the printed Mill replay command

Each replay must use the printed seed and generate the same value as the failing run. Without `mill` it skips the
Mill example; `RDG_REQUIRE_MILL=true`, which CI sets, makes that an error.

## Matrix

- Scala + sbt: `examples/scala-sbt` — core, the Scala module and the ScalaTest module
- Scala + Mill: `examples/scala-mill` — core, the Scala module and the MUnit module

Each example's README lists what its tests show.
