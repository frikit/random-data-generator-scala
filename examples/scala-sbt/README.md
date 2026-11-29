# Scala + sbt example

A ScalaTest consumer of `random-data-generator-scala_3` and `random-data-generator-scalatest_3`, with core, built by
sbt 1.13.0 with Scala 3.3.8.

## What it shows

- `ScalaSbtUsageTest`: `rdg[A]` and `rdgList` in a suite with `RdgSuite`, case classes with `Option`, `List` and a
  default, a case object, a seeded session of one's own that equals core's `ObjectGenerator`, and a field override.
- `ReplayExampleTest`: runs an unpinned failing suite, reads the printed sbt replay command, and replays the run with
  its seed through ScalaTest's config map: the replay generates the same customer.
- `CheckoutReplayDemo`: a failing test, canceled unless `RDG_EXAMPLE_FAILING=true`, whose printed replay command
  `scripts/verify_examples_local.sh` runs once.

## Run

```bash
./scripts/install_core.sh            # from the repository root
sbt clean publish                    # the modules, into .rdg-local-repo/
cd examples/scala-sbt
sbt test
```

To use other versions:

```bash
sbt -Drdg.version=<version> -Drdg.core.version=<core version> test
```
