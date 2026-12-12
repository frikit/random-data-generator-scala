#!/bin/bash
# Verify public documentation against the release, module and core facts in rdg.properties and the build files.

set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
FACTS_FILE="${REPO_ROOT}/rdg.properties"

fact() {
    local key="$1"
    awk -F= -v key="${key}" '$1 == key { print substr($0, index($0, "=") + 1) }' "${FACTS_FILE}"
}

fail() {
    echo "Documentation facts check failed: $*" >&2
    exit 1
}

# Fail with <message> when the extended regular expression matches any line of the given files or
# directories. Treats grep errors (exit >= 2: missing path, unreadable file) as failures, so a renamed file
# cannot read as "no match".
# Usage: reject_pattern <message> <ERE> [grep options...] <path>...
reject_pattern() {
    local message="$1" pattern="$2" status=0
    shift 2
    grep -rEnI -e "${pattern}" "$@" || status=$?
    case "${status}" in
        0) fail "${message}" ;;
        1) ;;
        *) fail "could not search for /${pattern}/ (grep exit status ${status})" ;;
    esac
}

DEVELOPMENT_VERSION="$(fact developmentVersion)"
LATEST_GA_VERSION="$(fact latestGaVersion)"
JAVA_MINIMUM_VERSION="$(fact javaMinimumVersion)"
PUBLISHED_MODULES="$(fact publishedModules)"
CORE_VERSION="$(fact coreVersion)"
CORE_REVISION="$(fact coreRevision)"

for value in "${DEVELOPMENT_VERSION}" "${JAVA_MINIMUM_VERSION}" "${PUBLISHED_MODULES}" "${CORE_VERSION}"; do
    [[ -n "${value}" ]] || fail "a required rdg.properties fact is empty"
done

# While core is a development build, its version names the commit that scripts/install_core.sh builds.
if [[ "${CORE_VERSION}" == *-dev.* ]]; then
    [[ "${CORE_REVISION}" =~ ^[0-9a-f]{40}$ ]] || fail "coreRevision must be a full 40-character commit SHA"
    [[ "${CORE_VERSION}" =~ ^[0-9]+\.[0-9]+\.[0-9]+-dev\.${CORE_REVISION:0:12}$ ]] \
        || fail "coreVersion ${CORE_VERSION} must be <X.Y.Z>-dev.<the first 12 characters of coreRevision>, with X.Y.Z the next core release"
fi

# The version that installation docs show: the latest release, or before the first release the version that
# the development line will release.
DOCUMENTED_VERSION="${LATEST_GA_VERSION:-${DEVELOPMENT_VERSION%-SNAPSHOT}}"

# Before the first release MiMa has no baseline and checks nothing. Once the line has moved past a release (the
# close-out commit after it), the public API of that release must be protected.
API_BASELINE_VERSION="$(fact apiBaselineVersion)"
if [[ -n "${LATEST_GA_VERSION}" && "${DEVELOPMENT_VERSION}" != "${LATEST_GA_VERSION}-SNAPSHOT" \
    && -z "${API_BASELINE_VERSION}" ]]; then
    fail "apiBaselineVersion is empty although ${LATEST_GA_VERSION} is released; set it to the release whose API ${DEVELOPMENT_VERSION} keeps"
fi

IFS=',' read -r -a modules <<< "${PUBLISHED_MODULES}"
for module in "${modules[@]}"; do
    grep -Fq "io.github.frikit:random-data-generator-${module}_3:${DOCUMENTED_VERSION}" "${REPO_ROOT}/README.md" \
        || fail "README has no random-data-generator-${module}_3:${DOCUMENTED_VERSION} coordinate"
    grep -Fq "\"io.github.frikit\" %% \"random-data-generator-${module}\" % \"${DOCUMENTED_VERSION}\"" "${REPO_ROOT}/README.md" \
        || fail "README has no sbt coordinate of random-data-generator-${module} ${DOCUMENTED_VERSION}"
    grep -Fq "\`${module}/\`" "${REPO_ROOT}/AGENTS.md" || fail "AGENTS.md repository layout does not list ${module}/"
    [[ -d "${REPO_ROOT}/${module}/src/main/scala" ]] || fail "published module ${module} has no sources"
done

if [[ -n "${LATEST_GA_VERSION}" ]]; then
    grep -Fq "The latest released version is \`${LATEST_GA_VERSION}\`" "${REPO_ROOT}/README.md" || fail "README latest GA version is stale"
    grep -Fq "The latest stable release is \`${LATEST_GA_VERSION}\`" "${REPO_ROOT}/VERSIONING.md" || fail "version policy latest GA is stale"
else
    grep -Fq "No version is released yet; the first release will be \`${DOCUMENTED_VERSION}\`" "${REPO_ROOT}/README.md" || fail "README does not say that ${DOCUMENTED_VERSION} is the first release"
    grep -Fq "No version is released yet; the first release will be \`${DOCUMENTED_VERSION}\`" "${REPO_ROOT}/VERSIONING.md" || fail "version policy does not say that ${DOCUMENTED_VERSION} is the first release"
fi
grep -Fq "current repository development line: \`${DEVELOPMENT_VERSION}\`" "${REPO_ROOT}/README.md" || fail "README development version is stale"
grep -Fq "The repository development line is \`${DEVELOPMENT_VERSION}\`" "${REPO_ROOT}/VERSIONING.md" || fail "version policy development line is stale"
# javaMinimumVersion is also the -release of the Scala and Java compilers (build.sbt).
grep -Fq "toolkit for Java ${JAVA_MINIMUM_VERSION} and later" "${REPO_ROOT}/README.md" || fail "README Java minimum is stale"
grep -Fq "| All modules | Java ${JAVA_MINIMUM_VERSION} or later" "${REPO_ROOT}/VERSIONING.md" || fail "version policy Java minimum is stale"

# The Scala version of the build, and the same one in the examples and the docs that name it.
SCALA_VERSION="$(sed -n 's/^ThisBuild \/ scalaVersion := "\(.*\)"$/\1/p' "${REPO_ROOT}/build.sbt")"
[[ -n "${SCALA_VERSION}" ]] || fail "build.sbt sets no ThisBuild / scalaVersion"
grep -Fq "Scala ${SCALA_VERSION}" "${REPO_ROOT}/VERSIONING.md" || fail "VERSIONING.md does not name Scala ${SCALA_VERSION}"

reject_pattern "current installation documentation contains snapshot coordinates" \
    'io\.github\.frikit:random-data-generator-[^`" ]*:[0-9]+\.[0-9]+\.[0-9]+-SNAPSHOT|"random-data-generator-[a-z]+" % "[0-9]+\.[0-9]+\.[0-9]+-SNAPSHOT"' \
    "${REPO_ROOT}/README.md" \
    "${REPO_ROOT}/docs"
# Every versioned coordinate of a module this repository publishes, in the installation docs, names the documented
# version: as group:artifact_3:version, and as the sbt "group" %% "artifact" % "version".
STALE_COORDINATES="$(python3 -I - "${DOCUMENTED_VERSION}" "${PUBLISHED_MODULES}" \
    "${REPO_ROOT}/README.md" "${REPO_ROOT}/docs" <<'PYTHON'
import pathlib, re, sys
version, modules, roots = sys.argv[1], sys.argv[2].split(","), sys.argv[3:]
artifact = "random-data-generator-(?:" + "|".join(map(re.escape, modules)) + ")"
patterns = [
    re.compile(r"io\.github\.frikit:(" + artifact + r")_3:([0-9][0-9A-Za-z.-]*)"),
    re.compile(r'"io\.github\.frikit" %%? "(' + artifact + r')" % "([^"]+)"'),
]
stale = set()
for root in map(pathlib.Path, roots):
    for file in [root] if root.is_file() else sorted(root.rglob("*.md")):
        text = file.read_text(encoding="utf-8")
        for pattern in patterns:
            for name, found in pattern.findall(text):
                if found != version:
                    stale.add(f"{file.name}: {name}:{found}")
print(", ".join(sorted(stale)))
PYTHON
)"
[[ -z "${STALE_COORDINATES}" ]] || fail "documentation names coordinates other than ${DOCUMENTED_VERSION}: ${STALE_COORDINATES}"

# The consumer examples default to the development line, coreVersion and the build's Scala version.
for example_file in "examples/scala-sbt/build.sbt" "examples/scala-mill/build.mill"; do
    for value in "${DEVELOPMENT_VERSION}" "${CORE_VERSION}" "${SCALA_VERSION}"; do
        grep -Fq "\"${value}\"" "${REPO_ROOT}/${example_file}" || fail "${example_file} does not use ${value}"
    done
done
# The Mill version that the Mill example names is the one CI installs.
MILL_VERSION="$(sed -n 's/^\/\/| mill-version: //p' "${REPO_ROOT}/examples/scala-mill/build.mill")"
[[ -n "${MILL_VERSION}" ]] || fail "examples/scala-mill/build.mill names no mill-version"
grep -Fq "MILL_VERSION: '${MILL_VERSION}'" "${REPO_ROOT}/.github/workflows/continuous-integration-workflow.yml" \
    || fail "CI does not install Mill ${MILL_VERSION}, the version of examples/scala-mill"

for script in install_core.sh pre_commit_check.sh verify_api_compatibility_check.sh verify_dependency_checksums.sh \
    verify_examples_local.sh verify_release_facts.sh; do
    [[ -x "${REPO_ROOT}/scripts/${script}" ]] || fail "scripts/${script} is not executable"
done
# The release runbook describes the release workflow and the system property of the release build that it runs.
RELEASE_WORKFLOW=".github/workflows/release-maven-central.yml"
[[ -f "${REPO_ROOT}/${RELEASE_WORKFLOW}" ]] || fail "${RELEASE_WORKFLOW} is missing"
grep -Fq "${RELEASE_WORKFLOW}" "${REPO_ROOT}/docs/release-runbook.md" || fail "release runbook does not name ${RELEASE_WORKFLOW}"
grep -Fq 'sys.props.get("rdg.releaseVersion")' "${REPO_ROOT}/project/RdgBuild.scala" \
    || fail "project/RdgBuild.scala does not read the system property rdg.releaseVersion"
for file in "${RELEASE_WORKFLOW}" docs/release-runbook.md; do
    grep -Fq -- "-Drdg.releaseVersion=" "${REPO_ROOT}/${file}" || fail "${file} does not name -Drdg.releaseVersion"
done

# The contributor docs name files, classes and commands so that a reader can open and run them, and llms.txt
# indexes them. Each name in backticks that looks like a repository path or a class, each relative link and anchor,
# each script, flag and test class of a command, and each entry of llms.txt must still resolve, so a rename or
# deletion fails here instead of leaving the docs pointing at nothing (scripts/contributor-docs-allowlist.txt lists
# the exceptions).
python3 -I "${REPO_ROOT}/scripts/verify_contributor_docs.py" "${REPO_ROOT}" || fail "the contributor docs name something that does not exist"

echo "Documentation facts verified: ${DOCUMENTED_VERSION} release docs, ${DEVELOPMENT_VERSION} development, ${#modules[@]} modules, core ${CORE_VERSION}, Scala ${SCALA_VERSION}, Mill ${MILL_VERSION}."
