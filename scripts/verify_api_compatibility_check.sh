#!/bin/bash
# Exercises the public API check (sbt mimaReportBinaryIssues) against a baseline that it publishes itself, so that the
# path a release depends on runs before the first release sets apiBaselineVersion, and keeps running after it:
#  1. the modules compared with themselves are compatible;
#  2. a baseline whose scala module also has a public class and one more method of a public object fails, and the
#     failure names each break on a line of its own;
#  3. against that baseline, the accepted-breaks file of the development line subtracts exactly the breaks it lists:
#     on a 0.N.0-SNAPSHOT line (accepted-breaks-0.N.txt) and on a major N.0.0-SNAPSHOT line (accepted-breaks-N.0.txt)
#     the check passes only when the file lists every break once and nothing else; on a 0.N.M patch line, an N.M.0
#     minor line from 1.0.0, 0.0.0, or with the file of another line, the file itself fails the check; the line is
#     developmentVersion, not the build version; and without a baseline every entry is stale.
# It works in a copy of the repository in a temporary directory, which it always deletes: the copy's rdg.properties
# sets developmentVersion and apiBaselineVersion for each run, the copy's scala/api holds the accepted-breaks files,
# and the baseline is published as 0.0.0-api-check into the copy's own .rdg-local-repo/, never to ~/.m2 or ~/.ivy2.
# The repository itself is only read, so its own accepted-breaks files play no part.
#
# Usage: ./scripts/verify_api_compatibility_check.sh
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# A version that no release has, and no snapshot.
BASELINE_VERSION="0.0.0-api-check"
PROBE_PACKAGE="io.github.frikit.rdg.scaladsl"
PROBE_DIRECTORY="scala/src/main/scala/${PROBE_PACKAGE//.//}"
MODULE="random-data-generator-scala"

cd "${REPO_ROOT}"
"${REPO_ROOT}/scripts/require_java21.sh"

WORK="$(mktemp -d "${TMPDIR:-/tmp}/random-data-generator-scala-api-check.XXXXXX")"
trap 'rm -rf "${WORK}"' EXIT
COPY="${WORK}/repository"
OUTPUT="${WORK}/check.log"

step() { echo; echo "==> $*"; }
fail() {
    echo "FAIL: $*" >&2
    echo "Output of the last sbt run:" >&2
    sed 's/^/  /' "${OUTPUT}" >&2
    exit 1
}
fact() { awk -F= -v key="$1" '$1 == key { print substr($0, index($0, "=") + 1) }' "${REPO_ROOT}/rdg.properties"; }

# Runs sbt in the copy with the given commands; the output goes to ${OUTPUT}, and the exit status is sbt's.
sbt_copy() {
    local status=0
    (cd "${COPY}" && sbt -batch -Dsbt.supershell=false -Dsbt.log.noformat=true "$@") > "${OUTPUT}" 2>&1 || status=$?
    return "${status}"
}

# Sets developmentVersion and apiBaselineVersion in the copy's rdg.properties, which build.sbt reads at load.
set_line() {
    awk -v development="$1" -v baseline="$2" '
        index($0, "developmentVersion=") == 1 { print "developmentVersion=" development; next }
        index($0, "apiBaselineVersion=") == 1 { print "apiBaselineVersion=" baseline; next }
        { print }' "${COPY}/rdg.properties" > "${WORK}/rdg.properties"
    mv "${WORK}/rdg.properties" "${COPY}/rdg.properties"
}

# Writes scala/api/<file> in the copy with a header comment and the given entries, after removing every other
# accepted-breaks file there.
accept_breaks() {
    local file="$1"
    shift
    rm -f "${COPY}/scala/api"/accepted-breaks-*.txt
    mkdir -p "${COPY}/scala/api"
    { echo "# Written by scripts/verify_api_compatibility_check.sh for one run of the check."; printf '%s\n' "$@"; } \
        > "${COPY}/scala/api/${file}"
}

# Requires that the last run passed and printed the given text.
expect_pass() {
    local status="$1" expected="$2"
    [[ "${status}" -eq 0 ]] || fail "the check failed, although it should pass with: ${expected}"
    grep -qF "${expected}" "${OUTPUT}" || fail "the check did not print: ${expected}"
    echo "OK: passed with ${expected}"
}

# Requires that the last run failed and printed the given text.
expect_failure() {
    local status="$1" expected="$2"
    [[ "${status}" -ne 0 ]] || fail "the check passed, although it should fail with: ${expected}"
    grep -qF "${expected}" "${OUTPUT}" || fail "the failure does not say: ${expected}"
    echo "OK: failed with ${expected}"
}

step "Copy the repository to ${WORK}"
mkdir -p "${COPY}"
while IFS= read -r -d '' file; do
    [[ -e "${file}" ]] || continue
    mkdir -p "${COPY}/$(dirname "${file}")"
    cp -p "${file}" "${COPY}/${file}"
done < <(git -C "${REPO_ROOT}" ls-files -z --cached --others --exclude-standard)
rm -f "${COPY}"/*/api/accepted-breaks-*.txt
# The pinned development core, which scripts/install_core.sh put into .rdg-local-repo/; a released core comes from
# Maven Central.
CORE_VERSION="$(fact coreVersion)"
if [[ "${CORE_VERSION}" == *-dev.* ]]; then
    CORE_DIRECTORY=".rdg-local-repo/io/github/frikit/random-data-generator-core/${CORE_VERSION}"
    [[ -d "${REPO_ROOT}/${CORE_DIRECTORY}" ]] \
        || { echo "FAIL: ${CORE_DIRECTORY} is missing; run scripts/install_core.sh first." >&2; exit 1; }
    mkdir -p "${COPY}/${CORE_DIRECTORY}"
    cp -p "${REPO_ROOT}/${CORE_DIRECTORY}"/* "${COPY}/${CORE_DIRECTORY}/"
fi

step "Publish the copy, with a probe class and object in the scala module, as the baseline ${BASELINE_VERSION}"
mkdir -p "${COPY}/${PROBE_DIRECTORY}"
printf 'package %s\n\nfinal class RemovedSinceBaseline\n\nobject ApiCheckProbe {\n  def kept: Int = 1\n  def removedSinceBaseline: Int = 2\n}\n' \
    "${PROBE_PACKAGE}" > "${COPY}/${PROBE_DIRECTORY}/ApiCheckProbe.scala"
sbt_copy "set ThisBuild / version := \"${BASELINE_VERSION}\"" publish || fail "publishing the baseline failed"
BASELINE_JAR="${COPY}/.rdg-local-repo/io/github/frikit/${MODULE}_3/${BASELINE_VERSION}/${MODULE}_3-${BASELINE_VERSION}.jar"
[[ -f "${BASELINE_JAR}" ]] || fail "publishing left no ${BASELINE_JAR}"

step "Compare the modules with themselves"
set_line "$(fact developmentVersion)" "${BASELINE_VERSION}"
status=0
sbt_copy mimaReportBinaryIssues || status=$?
IFS=',' read -r -a modules <<< "$(fact publishedModules)"
for module in "${modules[@]}"; do
    expect_pass "${status}" "random-data-generator-${module}: compatible with the ${BASELINE_VERSION} public API."
done

step "Compare the scala module without the probe class and one probe method with the baseline"
printf 'package %s\n\nobject ApiCheckProbe {\n  def kept: Int = 1\n}\n' "${PROBE_PACKAGE}" \
    > "${COPY}/${PROBE_DIRECTORY}/ApiCheckProbe.scala"
set_line 0.2.0-SNAPSHOT "${BASELINE_VERSION}"
status=0
sbt_copy mimaReportBinaryIssues || status=$?
expect_failure "${status}" "${MODULE} breaks the ${BASELINE_VERSION} public API ("
# The breaks exactly as the failure lists them, one per line, the form an accepted-breaks file lists.
BREAKS=()
while IFS= read -r found; do
    BREAKS+=("${found}")
done < <(awk '
    / breaks the .* public API \(/ { listing = 1; next }
    listing && /To fix it/ { exit }
    listing { sub(/^\[error\][[:space:]]+/, ""); print }' "${OUTPUT}")
BREAK_COUNT="${#BREAKS[@]}"
[[ "${BREAK_COUNT}" -ge 2 ]] || fail "the failure lists ${BREAK_COUNT} breaks, not one for the class and one for the method"
echo "The failure lists ${BREAK_COUNT} breaks:"
printf '  %s\n' "${BREAKS[@]}"
for expected in "${PROBE_PACKAGE}.RemovedSinceBaseline does not have a correspondent in current version" \
    "removedSinceBaseline()Int in "; do
    [[ " ${BREAKS[*]} " == *"${expected}"* ]] || fail "the failure does not list a break that names: ${expected}"
    echo "OK: listed ${expected}"
done
grep -qF "${MODULE} breaks the ${BASELINE_VERSION} public API (${BREAK_COUNT} incompatible changes not listed in scala/api/accepted-breaks-0.2.txt):" \
    "${OUTPUT}" || fail "the failure does not name the count and scala/api/accepted-breaks-0.2.txt"
UNLISTED_BREAK="${BREAKS[0]}"
OTHER_BREAKS=("${BREAKS[@]:1}")
STALE_BREAK="class ${PROBE_PACKAGE}.NeverInTheBaseline does not have a correspondent in current version"

step "Accept listed breaks on a 0.N line and on a major line, and nothing else"
for line in "0.2:0.2.0-SNAPSHOT" "2.0:2.0.0-SNAPSHOT"; do
    LINE="${line%%:*}"
    LINE_VERSION="${line#*:}"
    FILE="accepted-breaks-${LINE}.txt"
    set_line "${LINE_VERSION}" "${BASELINE_VERSION}"
    echo "-- development line ${LINE_VERSION}, scala/api/${FILE}"

    accept_breaks "${FILE}" "${OTHER_BREAKS[@]}"
    status=0
    sbt_copy mimaReportBinaryIssues || status=$?
    expect_failure "${status}" "${MODULE} breaks the ${BASELINE_VERSION} public API (1 incompatible change not listed in scala/api/${FILE}):"
    grep -qF "  ${UNLISTED_BREAK}" "${OUTPUT}" || fail "the failure does not list the unlisted break: ${UNLISTED_BREAK}"
    grep -qF "If the ${LINE} plan names this break, add each line above to scala/api/${FILE}" "${OUTPUT}" ||
        fail "the failure does not say how to list a break of the ${LINE} plan"

    # As a failure prints them, with sbt's tag and the indent: the check ignores both.
    accept_breaks "${FILE}" "${BREAKS[@]/#/[error]   }"
    status=0
    sbt_copy mimaReportBinaryIssues || status=$?
    expect_pass "${status}" "${MODULE}: compatible with the ${BASELINE_VERSION} public API (${BREAK_COUNT} accepted breaks in scala/api/${FILE})."

    accept_breaks "${FILE}" "${BREAKS[@]}" "${STALE_BREAK}"
    status=0
    sbt_copy mimaReportBinaryIssues || status=$?
    expect_failure "${status}" "scala/api/${FILE} lists 1 break that ${MODULE} no longer makes; delete each line below"
    grep -qF "  ${STALE_BREAK}" "${OUTPUT}" || fail "the failure does not list the stale entry: ${STALE_BREAK}"
done

echo "-- development line 0.2.0-SNAPSHOT, a break listed twice"
set_line 0.2.0-SNAPSHOT "${BASELINE_VERSION}"
accept_breaks accepted-breaks-0.2.txt "${BREAKS[@]}" "${UNLISTED_BREAK}"
status=0
sbt_copy mimaReportBinaryIssues || status=$?
expect_failure "${status}" "scala/api/accepted-breaks-0.2.txt lists 1 break more than once; keep one line each:"

echo "-- development line 0.2.0-SNAPSHOT, build version 0.2.0: the line is developmentVersion"
accept_breaks accepted-breaks-0.2.txt "${BREAKS[@]}"
status=0
sbt_copy 'set ThisBuild / version := "0.2.0"' mimaReportBinaryIssues || status=$?
expect_pass "${status}" "${MODULE}: compatible with the ${BASELINE_VERSION} public API (${BREAK_COUNT} accepted breaks in scala/api/accepted-breaks-0.2.txt)."

# A 0.N.M patch line, a minor line from 1.0.0 on and 0.0.0 accept no break, so any accepted-breaks file fails;
# another 0.N line rejects the file of 0.2.
for line_version in 0.2.1-SNAPSHOT 2.1.0-SNAPSHOT 0.0.0-SNAPSHOT; do
    echo "-- development line ${line_version}, scala/api/accepted-breaks-0.2.txt"
    set_line "${line_version}" "${BASELINE_VERSION}"
    status=0
    sbt_copy mimaReportBinaryIssues || status=$?
    expect_failure "${status}" "scala/api/accepted-breaks-0.2.txt exists, but the development line ${line_version} is neither a major N.0.0-SNAPSHOT nor a 0.N.0-SNAPSHOT"
done
echo "-- development line 0.3.0-SNAPSHOT, scala/api/accepted-breaks-0.2.txt"
set_line 0.3.0-SNAPSHOT "${BASELINE_VERSION}"
status=0
sbt_copy mimaReportBinaryIssues || status=$?
expect_failure "${status}" "scala/api/accepted-breaks-0.2.txt does not belong to the development line 0.3.0-SNAPSHOT, whose accepted breaks are in scala/api/accepted-breaks-0.3.txt"

echo "-- development line 0.2.0-SNAPSHOT without a baseline, scala/api/accepted-breaks-0.2.txt"
set_line 0.2.0-SNAPSHOT ""
status=0
sbt_copy mimaReportBinaryIssues || status=$?
expect_failure "${status}" "scala/api/accepted-breaks-0.2.txt lists ${BREAK_COUNT} breaks, but apiBaselineVersion is empty"

echo
echo "Public API check verified: it resolves a published baseline, accepts an unchanged API, reports a removed class and method, and accepts exactly the breaks that the accepted-breaks file of a 0.N or major development line lists."
