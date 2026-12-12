#!/bin/bash
# Run the local quality gate: the pinned core, formatting and license headers, documentation checks, compilation,
# public API compatibility and its self-test, tests with the coverage floor of each module, and the dependency
# checksums.
# Usage: ./scripts/pre_commit_check.sh [--fast]
#   --fast  Iteration mode: keep earlier compilation (no clean before the coverage run) and skip the self-test of the
#           public API check and the dependency checksum verification. Run the full gate before pushing.
# Exit code: 0 = all passed, non-zero = something failed.

set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
FAST=false

for arg in "$@"; do
    case "${arg}" in
        --fast) FAST=true ;;
        -h|--help)
            sed -n '2,8p' "${BASH_SOURCE[0]}"
            exit 0
            ;;
        *)
            echo "Unknown option: ${arg}" >&2
            echo "Usage: $0 [--fast]" >&2
            exit 2
            ;;
    esac
done

cd "${REPO_ROOT}"

# ── Helpers ───────────────────────────────────────────────────────────────────

GREEN="\033[0;32m"
RED="\033[0;31m"
RESET="\033[0m"

PASS="${GREEN}[PASS]${RESET}"
FAIL="${RED}[FAIL]${RESET}"

step() { echo; echo "==> $*"; }
ok()   { echo -e "${PASS} $*"; }
fail() { echo -e "${FAIL} $*"; }
skip() { echo; echo "==> Skipped in --fast mode: $*"; }
sbt_batch() { sbt -batch -Dsbt.supershell=false "$@"; }
fact() { awk -F= -v key="$1" '$1 == key { print substr($0, index($0, "=") + 1) }' "${REPO_ROOT}/rdg.properties"; }

# ── Steps ─────────────────────────────────────────────────────────────────────

if [ "${FAST}" = true ]; then
    echo "Fast mode: keeping earlier compilation; skipping the self-test of the public API check and the dependency checksums."
fi

step "Verify Java runtime"
if "${REPO_ROOT}/scripts/require_java21.sh"; then
    ok "Java runtime is 21+"
else
    fail "Java runtime check failed"
    exit 1
fi

step "Install random-data-generator-core when coreVersion is a development build"
if "${REPO_ROOT}/scripts/install_core.sh"; then
    ok "Core is the version that coreVersion names"
else
    fail "Installing the development core failed"
    exit 1
fi

step "Apply code formatting and license headers (scalafmtAll, scalafmtSbt, headerCreateAll)"
if sbt_batch scalafmtAll scalafmtSbt headerCreateAll; then
    ok "Formatting and headers applied"
else
    fail "Applying formatting or headers failed"
    exit 1
fi

step "Verify formatting and license headers (scalafmtCheckAll, scalafmtSbtCheck, headerCheckAll)"
if sbt_batch scalafmtCheckAll scalafmtSbtCheck headerCheckAll; then
    ok "Formatting and headers OK"
else
    fail "Formatting or header check failed — the step before rewrote what it could; review and re-check"
    exit 1
fi

step "Verify repository Markdown links"
if bash "${REPO_ROOT}/scripts/verify_markdown_links.sh"; then
    ok "Repository Markdown links OK"
else
    fail "Repository Markdown link verification failed"
    exit 1
fi

step "Verify documentation facts"
if bash "${REPO_ROOT}/scripts/verify_documentation_facts.sh"; then
    ok "Documentation facts OK"
else
    fail "Documentation facts verification failed"
    exit 1
fi

step "Compile all modules and check the public API (Test/compile, mimaReportBinaryIssues)"
API_BASELINE_VERSION="$(fact apiBaselineVersion)"
COMPILE_TASKS=(Test/compile mimaReportBinaryIssues)
if [ "${FAST}" = false ]; then
    COMPILE_TASKS=(clean "${COMPILE_TASKS[@]}")
fi
if sbt_batch "${COMPILE_TASKS[@]}"; then
    if [[ -z "${API_BASELINE_VERSION}" ]]; then
        ok "Compilation OK; no release yet, so MiMa has no baseline and compares nothing (apiBaselineVersion is empty)"
    else
        ok "Compilation OK; the public API keeps every ${API_BASELINE_VERSION} member binary compatible, except the breaks that the line's accepted-breaks files list"
    fi
else
    fail "Compilation or the MiMa check failed — see the problems listed above and docs/release-runbook.md, Accepted breaks"
    exit 1
fi

# The check above compares nothing before the first release, and afterwards never meets a break. This runs it in a
# copy of the repository against a baseline published there: once unchanged, once without a class and a method of
# that baseline, and then with the accepted-breaks files of 0.N, major, patch and minor development lines.
if [ "${FAST}" = true ]; then
    skip "self-test of the public API check"
else
    step "Verify that the public API check resolves a published baseline and reports a break"
    if bash "${REPO_ROOT}/scripts/verify_api_compatibility_check.sh"; then
        ok "The public API check accepts an unchanged API, reports a removed class and method, and accepts only the listed breaks of a 0.N or major line"
    else
        fail "The public API check does not work against a published baseline — see the output above"
        exit 1
    fi
fi

step "Run tests with coverage and enforce each module's floor (coverage test coverageReport)"
TEST_START=$(date +%s)
COVERAGE_OK=0
if sbt_batch coverage test coverageReport; then
    COVERAGE_OK=1
fi
TEST_END=$(date +%s)
TEST_SECS=$(( TEST_END - TEST_START ))
echo "  Tests and coverage took $(( TEST_SECS / 60 ))m $(( TEST_SECS % 60 ))s."

step "Coverage report (scoverage: statements, its counterpart of lines, and branches)"
printf "%-12s %10s   %8s\n" "MODULE" "STATEMENT%" "BRANCH%"
printf '─%.0s' {1..34}; echo ""
IFS=',' read -r -a coverage_modules <<< "$(fact publishedModules)"
for module in "${coverage_modules[@]}"; do
    XML="$(ls "${REPO_ROOT}/${module}"/target/scala-*/scoverage-report/scoverage.xml 2>/dev/null | head -n 1 || true)"
    if [[ -z "${XML}" ]]; then
        printf "%-12s %10s   %8s\n" "${module}" "no data" "no data"
        continue
    fi
    python3 -I - "${module}" "${XML}" <<'PYTHON'
import sys, xml.etree.ElementTree as ET
root = ET.parse(sys.argv[2]).getroot()
print("%-12s %9s%%   %7s%%" % (sys.argv[1], root.get("statement-rate"), root.get("branch-rate")))
PYTHON
done
if [ "${COVERAGE_OK}" -ne 1 ]; then
    fail "Tests failed, or a module is under its coverage floor (build.sbt) — see the output above and <module>/target/scala-*/scoverage-report/index.html"
    exit 1
fi
ok "Tests passed and every module meets its coverage floor"

if [ "${FAST}" = true ]; then
    skip "dependency checksum verification"
else
    step "Verify dependency checksums (dependency-checksums.txt)"
    if bash "${REPO_ROOT}/scripts/verify_dependency_checksums.sh"; then
        ok "Every resolved jar matches its recorded SHA-256"
    else
        fail "Dependency checksum verification failed — see docs/development/dependency-reproducibility.md"
        exit 1
    fi
fi

# ── Summary ───────────────────────────────────────────────────────────────────

echo
if [ "${FAST}" = true ]; then
    echo -e "${GREEN}============================================"
    echo -e " Fast checks passed. Run the full gate"
    echo -e " (without --fast) before pushing."
    echo -e "============================================${RESET}"
else
    echo -e "${GREEN}============================================"
    echo -e " All pre-commit checks passed. Safe to commit."
    echo -e "============================================${RESET}"
fi
