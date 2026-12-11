#!/bin/bash
# Verify that a proposed release version matches the checked-in release facts: the development line that releases
# it, its dated changelog section and links, latestGaVersion, and a released core. latestGaVersion names the latest
# version on Maven Central, so in the release commit it still names the previous release of the changelog, or nothing
# before the first release; the close-out commit after the release moves it (docs/release-runbook.md).
#
# A release depends on a core release on Maven Central, never on the development core that scripts/install_core.sh
# builds: so coreVersion must be a release (no -dev.), and dependency-checksums.txt must verify its jar, which
# scripts/verify_dependency_checksums.sh leaves out only while it is a development build.
#
# It reports every problem it finds, not only the first.
#
# Usage: ./scripts/verify_release_facts.sh <version>
# Exit code: 0 = the facts release <version>, non-zero = they do not.

set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
VERSION="${1:-}"
FACTS_FILE="${REPO_ROOT}/rdg.properties"
CHANGELOG="${REPO_ROOT}/CHANGELOG.md"
CHECKSUMS="${REPO_ROOT}/dependency-checksums.txt"
REPOSITORY_URL="https://github.com/frikit/random-data-generator-scala"

PROBLEMS=()
problem() { PROBLEMS+=("$*"); }

fact() {
    local key="$1"
    awk -F= -v key="${key}" '$1 == key { print substr($0, index($0, "=") + 1) }' "${FACTS_FILE}"
}

if [[ ! "${VERSION}" =~ ^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)(-[0-9A-Za-z.-]+)?(\+[0-9A-Za-z.-]+)?$ ]]; then
    echo "Release facts check failed: expected a SemVer release version, got ${VERSION:-<missing>}" >&2
    echo "Usage: $0 <version>" >&2
    exit 1
fi

LATEST_GA_VERSION="$(fact latestGaVersion)"
DEVELOPMENT_VERSION="$(fact developmentVersion)"
CORE_VERSION="$(fact coreVersion)"

[[ "${DEVELOPMENT_VERSION}" == "${VERSION}-SNAPSHOT" ]] ||
    problem "developmentVersion is ${DEVELOPMENT_VERSION}, expected ${VERSION}-SNAPSHOT"

# The documentation says that latestGaVersion is released, and GitHub shows main at once. So the release commit keeps
# the previous value.
[[ "${LATEST_GA_VERSION}" != "${VERSION}" ]] ||
    problem "latestGaVersion is already ${VERSION}: the release commit keeps it at the previous release (empty before the first), and the close-out commit moves it once Maven Central serves ${VERSION} (docs/release-runbook.md)"

if [[ "${CORE_VERSION}" == *-dev.* ]]; then
    problem "coreVersion ${CORE_VERSION} is a development build of core: a release depends on a core release on Maven Central (docs/release-runbook.md)"
elif [[ ! "${CORE_VERSION}" =~ ^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$ ]]; then
    problem "coreVersion ${CORE_VERSION:-<empty>} is not a core release (MAJOR.MINOR.PATCH)"
else
    CORE_JAR="https/repo1.maven.org/maven2/io/github/frikit/random-data-generator-core/${CORE_VERSION}/random-data-generator-core-${CORE_VERSION}.jar"
    grep -Eq "^[0-9a-f]{64}  ${CORE_JAR//./\\.}$" "${CHECKSUMS}" ||
        problem "dependency-checksums.txt does not verify ${CORE_JAR}: run scripts/verify_dependency_checksums.sh --write after moving coreVersion, and check the core jar's digest"
fi

if grep -Eq "^## \[${VERSION//./\\.}\] - [0-9]{4}-[0-9]{2}-[0-9]{2}$" "${CHANGELOG}"; then
    # The previous release is the next dated release heading below this one.
    PREVIOUS_VERSION="$(awk -v heading="## [${VERSION}] - " '
        index($0, heading) == 1 { found = 1; next }
        found && /^## \[[^]]+\] - [0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]$/ {
            sub(/^## \[/, "")
            sub(/\].*$/, "")
            print
            exit
        }
    ' "${CHANGELOG}")"

    # Until the close-out commit, the latest version on Maven Central is the previous release.
    if [[ "${LATEST_GA_VERSION}" != "${PREVIOUS_VERSION}" && "${LATEST_GA_VERSION}" != "${VERSION}" ]]; then
        if [[ -z "${PREVIOUS_VERSION}" ]]; then
            problem "latestGaVersion is ${LATEST_GA_VERSION} although CHANGELOG.md has no dated release heading below ${VERSION}: it stays empty until the close-out commit of the first release"
        else
            problem "latestGaVersion is ${LATEST_GA_VERSION:-empty}, expected ${PREVIOUS_VERSION}, the previous release in CHANGELOG.md: the release commit of ${VERSION} keeps it there (docs/release-runbook.md)"
        fi
    fi

    if [[ -z "${PREVIOUS_VERSION}" ]]; then
        # The first release has no earlier heading: its link names its own tag instead of a comparison.
        grep -Fqx "[${VERSION}]: ${REPOSITORY_URL}/releases/tag/v${VERSION}" "${CHANGELOG}" ||
            problem "CHANGELOG.md has no dated release heading below ${VERSION}, and its ${VERSION} link does not name tag v${VERSION}"
    else
        grep -Fqx "[${VERSION}]: ${REPOSITORY_URL}/compare/v${PREVIOUS_VERSION}...v${VERSION}" "${CHANGELOG}" ||
            problem "CHANGELOG.md ${VERSION} link does not compare from the previous release v${PREVIOUS_VERSION}"
    fi
else
    PREVIOUS_VERSION=""
    problem "CHANGELOG.md has no dated release heading '## [${VERSION}] - YYYY-MM-DD'"
fi
grep -Fqx "[Unreleased]: ${REPOSITORY_URL}/compare/v${VERSION}...HEAD" "${CHANGELOG}" ||
    problem "CHANGELOG.md Unreleased link does not compare from v${VERSION}"

if (( ${#PROBLEMS[@]} > 0 )); then
    echo "Release facts check failed for ${VERSION}:" >&2
    printf ' - %s\n' "${PROBLEMS[@]}" >&2
    exit 1
fi
if [[ -z "${PREVIOUS_VERSION}" ]]; then
    echo "Release facts verified: ${VERSION}, the first release, on core ${CORE_VERSION}."
else
    echo "Release facts verified: ${VERSION} after ${PREVIOUS_VERSION}, on core ${CORE_VERSION}."
fi
