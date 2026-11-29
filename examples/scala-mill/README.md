# Scala + Mill example

An MUnit consumer of `random-data-generator-scala_3` and `random-data-generator-munit_3`, with core, built by Mill
1.4.0 (`//| mill-version` in `build.mill`) with Scala 3.3.9.

## What it shows

- `ScalaMillUsageTest`: `rdg[A]`, `rdgList` and `rdgGenerator` in a suite with `RdgSuite`, case classes with
  `Vector`, `BigDecimal`, `Option` and a default, and a seeded session of one's own.
- `ReplayExampleTest`: runs an unpinned failing suite, reads the printed Mill replay command, which names the test
  module `app.test`, and replays the run with its seed: the replay generates the same order.
- `CheckoutReplayDemo`: a failing test, skipped unless `RDG_EXAMPLE_FAILING=true`, whose printed replay command
  `scripts/verify_examples_local.sh` runs once.

## Run

```bash
./scripts/install_core.sh            # from the repository root
sbt clean publish                    # the modules, into .rdg-local-repo/
cd examples/scala-mill
mill -i app.test
```

To use other versions:

```bash
mill -Drdg.version=<version> -Drdg.core.version=<core version> app.test
```
