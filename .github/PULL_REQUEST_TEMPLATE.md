## Summary

<!-- 1–3 sentences. What does this PR change and why? Lead with the why. -->

## Changes

<!--
Bulleted list of the meaningful changes. Group by module if relevant
(scala / scalatest / munit / docs / build).
-->

-

## Test plan

<!-- How did you verify the change? New tests, manual run, etc. -->

-

## Pre-submit checklist

- [ ] `./scripts/pre_commit_check.sh` passes locally (formatting, headers, compile,
      tests, each module's coverage floor, and the dependency checksums).
- [ ] Public-API changes are reflected in `README.md`, the Scaladoc, and
      `CHANGELOG.md` `[Unreleased]`.
- [ ] Public-API changes follow [VERSIONING.md](../VERSIONING.md): nothing is removed or changed
      incompatibly outside a major release, deprecations name their replacement, and existing seeded
      output changes only to restore a documented contract.
- [ ] A dependency change is recorded with `./scripts/verify_dependency_checksums.sh --write` and reviewed.
- [ ] No committed credentials, tokens, or local paths.

## Related

<!-- Linked issues, PRs, migration docs, or current roadmap items. For example: closes #123. -->
