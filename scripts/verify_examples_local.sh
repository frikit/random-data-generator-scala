#!/bin/bash
# Publish the modules of this repository into .rdg-local-repo/ next to the pinned core, then run the consumer examples
# against them:
#   - examples/scala-sbt (core, the Scala module and the ScalaTest module) with sbt;
#   - examples/scala-mill (core, the Scala module and the MUnit module) with Mill, when mill is on the path.
# In each example it also runs the failing demo suite once, takes the replay command that the failure printed for
# that build tool, runs it, and checks that the replay generated the same value with the printed seed.
#
# Nothing is read from or written to ~/.m2 or ~/.ivy2/local. RDG_REQUIRE_MILL=true, which CI sets, makes a missing
# mill an error instead of a skipped example. Never run two copies at once: they publish over each other.

set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
fact() { awk -F= -v key="$1" '$1 == key { print substr($0, index($0, "=") + 1) }' "${REPO_ROOT}/rdg.properties"; }
RDG_VERSION="$(fact developmentVersion)"
RDG_CORE_VERSION="$(fact coreVersion)"
export RDG_VERSION RDG_CORE_VERSION
export RDG_LOCAL_REPO="${REPO_ROOT}/.rdg-local-repo"

step() { echo; echo "==> $*"; }

"${REPO_ROOT}/scripts/require_java21.sh"
"${REPO_ROOT}/scripts/install_core.sh"

step "Publish random-data-generator-scala ${RDG_VERSION} into .rdg-local-repo (clean, so no coverage instrumentation)"
(cd "${REPO_ROOT}" && sbt -batch clean publish)

# Runs the demo suite of an example with RDG_EXAMPLE_FAILING=true, which must fail and print a replay command for
# <tool>; runs that command and checks that it reproduced the printed value with the printed seed.
# Usage: verify_replay <example directory> <tool label> <command that runs the demo suite...>
verify_replay() {
    local directory="$1" tool="$2"
    shift 2
    local first replay command value replayed seed
    first="$(cd "${directory}" && export RDG_EXAMPLE_FAILING=true && "$@" 2>&1 </dev/null || true)"
    value="$(grep -o 'rdg-example-value: [A-Z].*' <<< "${first}" | head -n 1 || true)"
    command="$(grep -o "Replay with ${tool}: .*" <<< "${first}" | head -n 1 | sed "s/^Replay with ${tool}: //" || true)"
    if [[ -z "${value}" || -z "${command}" ]]; then
        echo "${first}" >&2
        echo "The demo suite of ${directory} printed no value or no ${tool} replay command." >&2
        exit 1
    fi
    seed="$(grep -oE 'seed=-?[0-9]+' <<< "${command}" | head -n 1 | cut -d= -f2)"
    echo "  failing run printed: ${command}"
    replay="$(cd "${directory}" && export RDG_EXAMPLE_FAILING=true && eval "${command}" 2>&1 </dev/null || true)"
    replayed="$(grep -o 'rdg-example-value: [A-Z].*' <<< "${replay}" | head -n 1 || true)"
    if [[ "${replayed}" != "${value}" ]] || ! grep -q "failed with seed ${seed}, set by" <<< "${replay}"; then
        echo "${replay}" >&2
        echo "The printed ${tool} command did not replay seed ${seed} with the same value." >&2
        echo "  first:  ${value}" >&2
        echo "  replay: ${replayed}" >&2
        exit 1
    fi
    echo "  the replay used seed ${seed} and generated the same value"
}

step "examples/scala-sbt: sbt test"
(cd "${REPO_ROOT}/examples/scala-sbt" && sbt -batch clean test)

step "examples/scala-sbt: run the printed sbt replay command"
verify_replay "${REPO_ROOT}/examples/scala-sbt" sbt \
    sbt -batch "testOnly io.github.frikit.rdg.examples.CheckoutReplayDemo"

if command -v mill >/dev/null 2>&1; then
    MILL_EXAMPLE="${REPO_ROOT}/examples/scala-mill"
    # The printed replay command runs Mill with its daemon, as a user would; stop that daemon however the script
    # ends, so none is left behind. Every other Mill call here runs without one.
    trap '(cd "${MILL_EXAMPLE}" && mill shutdown >/dev/null 2>&1 || true)' EXIT
    step "examples/scala-mill: mill app.test ($(cd "${MILL_EXAMPLE}" && mill --no-daemon --version 2>/dev/null | head -n 1))"
    (cd "${MILL_EXAMPLE}" && rm -rf out && mill --no-daemon app.test)

    step "examples/scala-mill: run the printed Mill replay command"
    verify_replay "${MILL_EXAMPLE}" Mill \
        mill --no-daemon app.test.testOnly io.github.frikit.rdg.examples.CheckoutReplayDemo
elif [[ "${RDG_REQUIRE_MILL:-}" == true ]]; then
    echo "mill is not on the path, and RDG_REQUIRE_MILL is true." >&2
    exit 1
else
    step "Skipped examples/scala-mill: mill is not on the path"
fi

echo
echo "Examples verified against random-data-generator-scala ${RDG_VERSION} and core ${RDG_CORE_VERSION}."
