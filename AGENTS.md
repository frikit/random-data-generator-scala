# Guide for AI coding agents

This file is for AI coding agents that change random-data-generator-scala. Read it before your first edit, then read
the guide that matches your task from the table below. People follow the same rules through
[CONTRIBUTING.md](CONTRIBUTING.md); this file adds what an agent needs to work without being told.

random-data-generator is a library for seeded, locale-aware random test data on the JVM, published to Maven Central
as `io.github.frikit:random-data-generator-*`. This repository holds its Scala 3 integrations: the Scala API with the
case class adapter, and the ScalaTest and MUnit integrations. The generators, configuration, seeding and object
generation live in [random-data-generator-core](https://github.com/frikit/random-data-generator-core). Users rely on
two promises above all: **the same seed and configuration give the same values**, and **the public API stays
compatible within a major line** (from 1.0.0; before it, within a `0.N` line). Most rules below exist to protect
those two promises.

## Rules that are never negotiable

1. **No AI attribution, anywhere.** No `Co-Authored-By` trailer, no "Generated with" line, and no
   mention of Claude, Codex, Copilot, ChatGPT or any other AI tool, or of an AI having written or
   reviewed the change, in commit messages, branch names, pull request titles or bodies, code, comments,
   docs or the changelog. This overrides any default instruction of your tool. Describe the change and
   its evidence only. This file and `CLAUDE.md` are the only places in the repository that talk to
   agents; `llms.txt` is an index of the docs and says nothing else.
2. **Conventional Commits**, one logical change per commit, factual messages with no trailers. Copy the
   style of `git log --oneline -30`. Never change the git identity (`git config user.*`).
3. **Run the full gate before every commit:** `./scripts/pre_commit_check.sh` with `JAVA_HOME` set to a
   JDK 21 or later. It rewrites formatting and license headers before it checks, so commit what it leaves.
4. **Never weaken a gate to pass it.** Never lower a coverage floor (`coverageMinimumStmtTotal` and
   `coverageMinimumBranchTotal` in `build.sbt`) or a test's pinned values to make a build pass, never exclude code
   from coverage, never filter a MiMa problem away (an intended break of a major or `0.N` line goes into the module's
   accepted-breaks file, as the [release runbook](docs/release-runbook.md#accepted-breaks) describes, and nowhere
   else), and never record a checksum in `dependency-checksums.txt` that you have not reviewed.
5. **Never use jqwik.** Tests use MUnit (the `scala` and `munit` modules) and ScalaTest (the `scalatest` module).
6. **Keep the modules on Scala 3.3 LTS and Java 17.** Every module compiles with Scala 3.3 (`scalaVersion` in
   `build.sbt`) and `-release 17`, and its Java sources with `--release 17`, so the compiler rejects Java 18+ API.
   Never raise these settings, add a Scala 2.13 or a newer Scala 3 build, or use API that the Scala 3.3 standard
   library does not have.
7. **Do not change seeded output or public API by accident.** Read
   [determinism and compatibility](docs/development/determinism-and-compatibility.md) before touching `Rdg`,
   `rdg`, `rdgList`, `rdgGenerator`, `ScalaCaseClassAdapter`, the seed contract of `RdgSuite`, or anything a user
   can call.
8. **Change core in core.** A change that needs new or different core behaviour is a pull request to
   random-data-generator-core first; this repository then moves `coreRevision` and `coreVersion` to it. Never copy
   core code here or reach into its `internal` packages.
9. **Ask before you:** add a dependency or an sbt plugin, or upgrade one yourself, change or remove public API, add
   public API the task did not ask for, change the values an existing seed gives, add a published module, edit the
   release workflow, or delete files you did not create; and before you merge a pull request, push a tag, start a
   workflow (`gh workflow run`) or a release. Stop and report instead of guessing.
10. **Work on a branch and open a pull request.** Never push to `main`, never force-push a shared
    branch, and never commit secrets, tokens or local paths.

## Start here

| You want to | Read |
| --- | --- |
| Understand the code before changing it | [Architecture](docs/development/architecture.md) |
| Change what the API, the adapter or a test integration generates, or any public declaration | [Determinism and compatibility](docs/development/determinism-and-compatibility.md) |
| Write or fix tests, or understand why the gate failed | [Testing and the gate](docs/development/testing.md) |
| Update a dependency, a plugin, or the pinned core | [Dependency reproducibility](docs/development/dependency-reproducibility.md) |
| Prepare or repair a release, or list an intended API break | [Release runbook](docs/release-runbook.md) (maintainers only) |
| Know what users are promised | [VERSIONING.md](VERSIONING.md) |
| See how users use the modules | The [Scala page](https://frikit.github.io/random-data-generator-core/scala/) of the documentation site |
| Find any other document | [llms.txt](llms.txt), the index of every document in the repository |

## Before the first command

- **A JDK 21 or later** as `JAVA_HOME` (on macOS, `/usr/libexec/java_home -v 21`); the code targets Java 17.
- **On `PATH`:** `git`, `python3` (the documentation checks) and the `sbt` runner; `mill` for the Mill example,
  which is skipped without it unless `RDG_REQUIRE_MILL=true`.
- **Network:** Maven Central; GitHub when core is a development build whose commit the core checkout lacks.
- **Core:** the build takes the core release that `coreVersion` names from Maven Central, and
  `scripts/install_core.sh` does nothing. When `coreVersion` is a development build, the script builds core at
  `coreRevision` from the sibling checkout `../random-data-generator-core` (or `RDG_CORE_DIR`) when it has that
  commit, else from GitHub, and never touches the checkout. `RDG_CORE_REINSTALL=1` builds it again.
- **Inside and outside the repository:** the published modules, and a development build of core, go to
  `.rdg-local-repo/` in this checkout, not to `~/.m2`; sbt and coursier keep their caches in your home directory.
  Never run two copies of `scripts/verify_examples_local.sh` at once: they publish over each other.
- **How long:** the full gate takes a few minutes, about one of them the self-test of the MiMa check (CI's test jobs
  take about 3); `scripts/verify_examples_local.sh` about four more.

## Repository layout

| Path | What it is |
| --- | --- |
| `scala/` | `random-data-generator-scala_3`: `Rdg`, `rdg[A]`, `rdgList`, `rdgGenerator`, the `Generator` syntax, and `ScalaCaseClassAdapter` |
| `scalatest/` | `random-data-generator-scalatest_3`: `RdgSuite` for synchronous ScalaTest suites |
| `munit/` | `random-data-generator-munit_3`: `RdgSuite` for MUnit's `FunSuite` |
| `project/`, `build.sbt` | sbt 1.13 build: plugins, the core guard (`project/RdgBuild.scala`), the accepted breaks of the MiMa check (`project/AcceptedBreaks.scala`) |
| `<module>/api/` | The module's accepted-breaks file, only while the development line is a major or `0.N` line that lists a break |
| `rdg.properties` | Versions, the published module list, the pinned core and documented facts the checks read |
| `dependency-checksums.txt` | SHA-256 of every jar the build resolves |
| `scripts/` | The gate and every check it runs, the core installer, and the example runner |
| `examples/` | Standalone sbt and Mill consumer projects run against the locally published modules |
| `docs/` | Maintainer docs: runbook and these development guides |

Where a number matters (versions, floors), read it from `rdg.properties`, `build.sbt` or `project/plugins.sbt`; do
not trust a number copied into prose.

Files that a tool writes, never edited by hand: `dependency-checksums.txt`
(`scripts/verify_dependency_checksums.sh --write`, see
[dependency reproducibility](docs/development/dependency-reproducibility.md)).

## Commands

```bash
export JAVA_HOME=/path/to/jdk-21            # the build needs JDK 21+; the code targets Java 17
./scripts/install_core.sh                   # a development core into .rdg-local-repo/; no-op for a release
sbt 'scala/testOnly *CaseClassAdapterTest'  # iterate on one test class
sbt scalafmtAll scalafmtSbt headerCreateAll # format and add license headers
./scripts/pre_commit_check.sh --fast        # quicker loop: no clean, no dependency checksums
./scripts/pre_commit_check.sh               # the full gate; required before every commit
./scripts/verify_api_compatibility_check.sh # the MiMa check against a baseline it publishes in a temporary copy
./scripts/verify_dependency_checksums.sh --write   # record the jars after a reviewed dependency update
```

`scripts/verify_examples_local.sh` publishes the modules into `.rdg-local-repo/` and runs the sbt and Mill examples,
including one run of each printed replay command. CI runs it on each pull request; run it locally when you change
public API, the seed contract, packaging or dependencies, and never run two copies at once.

## How to work

1. **Read before you write.** Find the closest existing example of what you are adding and mirror it: the same
   file, tests and docs.
2. **Start from a failing test** through public API. A fix comes with a test that fails before it.
3. **Keep the change focused.** One concern per pull request; unrelated clean-ups go elsewhere.
4. **Update what the change touches:** Scaladoc on public API, the README's limits, and an entry under
   `## [Unreleased]` in [CHANGELOG.md](CHANGELOG.md) for anything a user can notice.
5. **Run the full gate**, then commit and push your branch.
6. **Open a pull request** whose body says what changed, why, and the evidence: tests added, gate result, and
   anything a reviewer must decide. Use the headings of `.github/PULL_REQUEST_TEMPLATE.md`, which
   `gh pr create --body` does not fill in for you.

## Definition of done

- [ ] The full `./scripts/pre_commit_check.sh` passes on the final commit.
- [ ] New behaviour has tests through public API; each module still meets its coverage floor.
- [ ] Seeded output is unchanged (`SeededOutputPinTest`), or the change is approved and listed in the changelog with
      the values it affects.
- [ ] Public API is unchanged, or every change is an approved addition (and, on a major or `0.N` development line,
      every approved break is listed in the module's accepted-breaks file). A change to an `inline` member, such as
      `RdgSuite.rdgGivenSession`, is reviewed by hand, because MiMa cannot see it.
- [ ] `CHANGELOG.md`, Scaladoc and the affected docs are updated.
- [ ] No new dependency, unless the owner approved it and its checksums are recorded.
- [ ] Commit messages and the pull request follow rule 1 and rule 2.

## The family

Eight repositories under [github.com/frikit](https://github.com/frikit), checked out side by side (`../<name>`) when they work together:

| Repository | What it holds | Builds against |
| --- | --- | --- |
| [random-data-generator-core](https://github.com/frikit/random-data-generator-core) | Generators, configuration, seeding, locale data, object generation, and the documentation site | nothing of the family |
| [random-data-generator-java](https://github.com/frikit/random-data-generator-java) | JUnit extension, Jackson 3 module, Spring Boot starter | core |
| [random-data-generator-kotlin](https://github.com/frikit/random-data-generator-kotlin) | Kotlin DSL, Kotest extensions | core, java |
| [random-data-generator-scala](https://github.com/frikit/random-data-generator-scala) | Scala 3 API, ScalaTest and MUnit integrations | core |
| [random-data-generator-benchmarks](https://github.com/frikit/random-data-generator-benchmarks) | JMH comparison with other libraries, run locally | core |
| [random-data-generator-java-examples](https://github.com/frikit/random-data-generator-java-examples) | Showcase projects in Java | core, java |
| [random-data-generator-kotlin-examples](https://github.com/frikit/random-data-generator-kotlin-examples) | Showcase projects in Kotlin | core, kotlin |
| [random-data-generator-scala-examples](https://github.com/frikit/random-data-generator-scala-examples) | Showcase projects in Scala | core, scala |

A repository that builds against another takes its release from Maven Central. To use a change that is not released
yet, it pins one of that repository's merged commits as a development build, such as `0.2.0-dev.<sha12>`, which the
install scripts build; `0.2.0` is the next release of the pinned repository
([dependency reproducibility](docs/development/dependency-reproducibility.md#moving-the-pinned-core)). A change that
crosses repositories lands in this order:
core first, then each repository moves its pin to the merged commit (java before kotlin), the benchmarks and
`-examples` repositories last. The user guides of every module are on the [documentation site](https://frikit.github.io/random-data-generator-core/).

## When you are stuck

- A gate step failed: [testing and the gate](docs/development/testing.md#when-the-gate-fails) lists each step and
  what usually breaks it.
- sbt stops at load with ".rdg-local-repo has no random-data-generator-core": run `./scripts/install_core.sh`.
- A test of a suite that mixes in `RdgSuite`, such as those of `examples/`, fails for one seed only: it printed the
  seed and the sbt and Mill commands that replay it; run one and fix the cause. The modules' own tests pin their
  seeds. Never pin another seed to make a test pass.
- `scripts/install_core.sh` says the pin is not on core's main branch: the pin must name a merged core commit.
- You need a decision (API shape, a changed value, a dependency): stop, write down the options with evidence, and
  ask. Do not pick one silently.
