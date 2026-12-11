# Documentation Map

This directory contains the maintainer documentation of random-data-generator-scala. Released history is kept in
Git, release tags and the [changelog](../CHANGELOG.md).

## Use the modules

[README.md](../README.md) shows each module and lists the limits of this version, [VERSIONING.md](../VERSIONING.md)
says what users are promised, and [the examples](../examples/README.md) are standalone sbt and Mill consumer builds.
The family documentation site in random-data-generator-core has no Scala guide yet.

## Release

- [Release runbook](release-runbook.md) — one-time setup, the release build and workflow, the release facts, cutting a
  release, recovery, and the public API check with its accepted breaks

## Develop

- [Contributing](../CONTRIBUTING.md) — workflow, quality gates, and maintenance tools
- [Architecture](development/architecture.md) — modules, how they are compiled, the types that matter, and how they
  use core
- [Determinism and compatibility](development/determinism-and-compatibility.md) — how sessions, the adapter and the
  test integrations decide values, and keeping that and the public API stable
- [Testing and the gate](development/testing.md) — test sets, patterns, the pre-commit gate, and fixes for each
  failing step
- [Dependency reproducibility](development/dependency-reproducibility.md) — resolvers, the pinned core, and the
  dependency checksums
- [AGENTS.md](../AGENTS.md) — the repository's rules and reading order in one page

## Maintenance rules

- Public installation examples use `latestGaVersion` from `rdg.properties`, or before the first release the version
  that the development line will release.
- Repository-local consumer examples use `developmentVersion` and `coreVersion`, and the Scala version of
  `build.sbt`.
- Internal Markdown links and documentation facts are checked by the pre-commit gate and CI.
