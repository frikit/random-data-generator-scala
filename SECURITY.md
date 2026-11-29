# Security Policy

## Supported Versions

Only the latest release is maintained (see [VERSIONING.md](VERSIONING.md)). A security fix
ships as a new release on the current line; earlier releases receive no fixes.

| Version | Supported |
| ------- | --------- |
| latest release | Yes |
| earlier releases | No |

## Reporting a Vulnerability

Please **do not open a public GitHub issue** for security reports.

1. Open a private report through GitHub's
   [Security Advisories](https://github.com/frikit/random-data-generator-scala/security/advisories/new)
   form (preferred — it scopes the discussion and lets us coordinate a CVE if
   needed).
2. If GitHub Security Advisories are not available to you, email
   <ofrikit94@gmail.com> with the subject prefix `[random-data-generator security]` and a
   clear description of the issue plus steps to reproduce.

You will get an acknowledgement within **5 business days**. Expect updates
on the triage outcome and target fix window within **15 business days** of
acknowledgement.

## Disclosure Process

- We work with the reporter on a fix in a private fork.
- A CVE is requested when impact warrants one.
- The fix is released, the advisory is published, and the reporter is
  credited (unless they prefer to remain anonymous).

## Scope

In scope:

- Code and metadata in this repository's published modules (`random-data-generator-scala_3`,
  `random-data-generator-scalatest_3`, `random-data-generator-munit_3`). The core is in scope of
  [random-data-generator-core](https://github.com/frikit/random-data-generator-core/security), and the JUnit,
  Jackson and Spring Boot modules of
  [random-data-generator-java](https://github.com/frikit/random-data-generator-java/security).
- Build and release tooling that ships in the repository
  (`scripts/`, `.github/workflows/`).

Out of scope:

- Third-party dependencies, ScalaTest, MUnit and the Scala standard library among them (please report upstream).
- Issues that require attacker-controlled input fed directly into reflective
  generators with a deliberately hostile classloader — random-data-generator is a
  test/fixture library and is not intended as a sandboxed runtime.
