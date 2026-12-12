# Contributing to random-data-generator-scala

This repository holds the Scala 3 API, the ScalaTest integration and the MUnit integration of random-data-generator.
This document describes the workflow and requirements for contributing.

Before changing code, read the development guides: [architecture](docs/development/architecture.md),
[determinism and compatibility](docs/development/determinism-and-compatibility.md),
[testing and the gate](docs/development/testing.md) and
[dependency reproducibility](docs/development/dependency-reproducibility.md). The rules in [AGENTS.md](AGENTS.md)
apply to every change.

Generators, configuration, seeding, recipes and object generation live in
[random-data-generator-core](https://github.com/frikit/random-data-generator-core). A change that needs new or
different core behaviour is a pull request to core first; this repository then moves its pinned core to it, as
[moving the pinned core](docs/development/dependency-reproducibility.md#moving-the-pinned-core) describes.

## Prerequisites

- **Java 21** (Temurin recommended) to build: `scripts/install_core.sh` builds core with Gradle, which needs it
- sbt (any 1.x or 2.x runner; `project/build.properties` selects sbt 1.13.1)
- `git`, `python3`, and network access to GitHub unless a checkout of random-data-generator-core sits next to this one
- Mill 1.x, to run the Mill example (`examples/scala-mill` names the version)

Verify your setup:

```bash
java -version   # must report 21+
sbt --script-version
./scripts/install_core.sh
```

The build takes core from Maven Central, at the release that `coreVersion` in `rdg.properties` names, and
`./scripts/install_core.sh` then does nothing. When `coreVersion` is a development build of core instead, the script
builds the core commit that `coreRevision` names and publishes it into `.rdg-local-repo/` at the repository root,
which git ignores and `sbt clean` leaves alone; sbt stops at load with a message when it is missing or was put there
some other way. The pre-commit gate and CI run the script themselves. Neither the build nor the scripts read or write
`~/.m2` or `~/.ivy2/local`.

The published modules run on Java 17 or later and are read by Scala 3.3 compilers, so their code keeps to the Java
17 API and to Scala 3.3: the build compiles them with `-release 17` and Scala 3.3, and CI runs their tests on Java
17, 21 and 25.

## Development workflow

1. **Fork** the repository and clone your fork.
2. **Create a branch** from `main` for your change.
3. **Make your changes** — keep commits focused and atomic.
4. **Run the pre-commit checks** before pushing:

   ```bash
   ./scripts/pre_commit_check.sh
   ```

   The full gate installs the pinned core, applies formatting and license headers, then verifies them, Markdown
   links, documentation facts, compilation, the MiMa check and its self-test, all tests with each module's coverage
   floor, and the dependency checksums.

   While iterating, `./scripts/pre_commit_check.sh --fast` runs the same steps without the `clean` before
   compiling, without the self-test of the MiMa check and without the dependency checksums. Run the full gate before
   pushing.

5. **Open a pull request** against `main`.

## Code quality gates

- **Coverage**: scoverage measures statements and branches of each published module; `build.sbt` sets a floor for
  both, from the first measurement, and `coverageReport` fails under it. The gate prints each module's coverage.
  Raise a floor when you add tests; never lower one. New code still needs behaviour tests.
- **Public API compatibility**: a patch release keeps the public API that [VERSIONING.md](VERSIONING.md) defines, and
  from 1.0.0 so does a minor release; before 1.0.0 a minor release, such as 0.2.0, may break it, like a major
  release from 1.0.0, and the changelog lists each break. Once `apiBaselineVersion` names a release,
  `mimaReportBinaryIssues` compares each module with it. On a major or `0.N` development line, each break that the
  release plan names is listed, exactly as the check prints it, in `<module>/api/accepted-breaks-N.0.txt` or
  `<module>/api/accepted-breaks-0.N.txt` in the same pull request, and review approves each entry; see
  [Accepted breaks](docs/release-runbook.md#accepted-breaks). Until the first release there is no baseline, and the
  check passes without comparing anything; `scripts/verify_api_compatibility_check.sh`, part of the full gate, shows
  that it works against a baseline that it publishes in a temporary copy. MiMa does not see
  `inline` members or Scala-level details such as default arguments, so tests and the examples protect them.
- **Documentation**: the gate and CI check repository links, and the version, module and Scala facts in
  `rdg.properties` and `build.sbt` against the docs and the examples.
- **Dependency integrity**: `scripts/verify_dependency_checksums.sh` compares the SHA-256 of every jar that the
  build, the Scala compiler and the meta-build resolve with `dependency-checksums.txt`. See
  [dependency reproducibility](docs/development/dependency-reproducibility.md) for updating it.
- **Formatting**: scalafmt (`.scalafmt.conf`) formats Scala sources and sbt files, and sbt-header adds the MIT license
  header from `LICENSE_HEADER` to Scala and Java sources. Run `sbt scalafmtAll scalafmtSbt headerCreateAll`.
- **Tests**: all tests must pass. The `scala` and `munit` modules test with MUnit, the `scalatest` module with
  ScalaTest; never jqwik.

CI runs the tests on Java 17, 21 and 25, the checks on Java 21, and both consumer examples, with Mill installed from
Maven Central against a recorded checksum.

## Maintenance tools

- `scripts/install_core.sh` installs a development build of core at `coreRevision` into `.rdg-local-repo/`, and does
  nothing for a core release; `RDG_CORE_DIR` names another core checkout, and `RDG_CORE_REINSTALL=1` rebuilds it.
- `scripts/verify_dependency_checksums.sh --write` records the jars after a reviewed dependency update.
- `scripts/verify_examples_local.sh` publishes the modules into `.rdg-local-repo/` and runs the examples;
  `RDG_REQUIRE_MILL=true` makes a missing `mill` an error instead of a skipped example.

## Pull request guidelines

- Keep PRs focused on a single concern.
- Include tests for new functionality.
- Update relevant documentation if the public API changes, the README's limits included.
- Describe user-visible changes in the `Unreleased` section of [CHANGELOG.md](CHANGELOG.md).
- Ensure the full `./scripts/pre_commit_check.sh` (without `--fast`) passes locally before requesting review.
- Write a clear PR description explaining *what* and *why*.

## Reporting issues

Use [GitHub Issues](https://github.com/frikit/random-data-generator-scala/issues) for bug reports and feature
requests in these modules, and [core's issues](https://github.com/frikit/random-data-generator-core/issues) for
generators and object generation. Include the Java, Scala and build tool versions, the ScalaTest or MUnit version
when it concerns those modules, a minimal reproduction, and expected against actual behaviour.

## License

By contributing, you agree that your contributions will be licensed under the [MIT License](LICENSE).
