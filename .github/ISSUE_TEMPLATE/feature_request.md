---
name: Feature request
about: Propose a new API, a Scala type to support, or an integration
title: "[feature] "
labels: enhancement
---

## Use case

What are you trying to do? Describe the problem before the solution — what fixture, case class shape, or test
scenario does random-data-generator-scala not support today?

## Proposed API or behavior

A short sketch of the API you'd like to call. Pseudocode is fine:

```scala
// example
val order = rdg[Order]
```

## Alternatives considered

Existing generators, overrides, or integrations you tried first and why they didn't fit.

## Scope

- Should it live in a module here, or in random-data-generator-core?
- Does it need Scala type information at compile time (for example a `Mirror`)?

## Anything else

Links to references, sample data, related issues, etc.
