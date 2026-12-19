#!/usr/bin/env bash
# Runs the NeoForge GameTest server non-interactively and validates the result from the log.
#
# Usage:
#   scripts/run-gametests.sh [extra gradle args...]
#
# Environment overrides:
#   GAMETEST_LOG_FILE   log path (default: run/logs/gametests-run.log)
#   GAMETEST_RUN_DIR    run directory (default: <project>/run)
#   GAMETEST_GRADLE_TASK task to run (default: runGameTestServer)
#
# Notes:
#   - Does not delete worlds or other run/ contents; only ensures run/eula.txt is accepted.
#   - GameTestServer's exit code is the number of failed required tests, but a missing EULA
#     exits 0 without running tests, so explicit log markers are required for success.
set -uo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
cd "$PROJECT_ROOT"

RUN_DIR="${GAMETEST_RUN_DIR:-$PROJECT_ROOT/run}"
LOG_FILE="${GAMETEST_LOG_FILE:-$RUN_DIR/logs/gametests-run.log}"
EULA_FILE="$RUN_DIR/eula.txt"
GRADLE_TASK="${GAMETEST_GRADLE_TASK:-runGameTestServer}"

mkdir -p "$RUN_DIR" "$(dirname "$LOG_FILE")"

# Ensure the EULA is accepted (NeoForge auto-accepts it for GameTest servers, but this also
# keeps the shared run/ directory consistent with runServer and avoids exit-0 EULA aborts).
if [[ ! -f "$EULA_FILE" ]] || ! grep -qiE '^[[:space:]]*eula[[:space:]]*=[[:space:]]*true[[:space:]]*$' "$EULA_FILE"; then
    printf 'eula=true\n' > "$EULA_FILE"
fi

GRADLE_PID=""
cleanup() {
    local status=$?
    if [[ -n "$GRADLE_PID" ]] && kill -0 "$GRADLE_PID" 2>/dev/null; then
        # Terminate the Gradle invocation and any children we can see. Gradle cancels the
        # runGameTestServer task, which stops its forked GameTest server process.
        pkill -TERM -P "$GRADLE_PID" 2>/dev/null || true
        kill -TERM "$GRADLE_PID" 2>/dev/null || true
        sleep 1
        pkill -KILL -P "$GRADLE_PID" 2>/dev/null || true
        kill -KILL "$GRADLE_PID" 2>/dev/null || true
    fi
    exit "$status"
}
trap cleanup INT TERM HUP

START_TIME="$(date +%s)"
LOG_FILE="$LOG_FILE" GRADLE_TASK="$GRADLE_TASK" bash -c '
    set -o pipefail
    ./gradlew --console=plain "$GRADLE_TASK" "$@" 2>&1 | tee "$LOG_FILE"
    exit "${PIPESTATUS[0]}"
' -- "$@" &
GRADLE_PID=$!
wait "$GRADLE_PID"
GRADLE_STATUS=$?
GRADLE_PID=""
trap - INT TERM HUP

END_TIME="$(date +%s)"
DURATION="$((END_TIME - START_TIME))"

grep_quiet() { grep -q "$1" "$LOG_FILE"; }
grep_quiet_i() { grep -qi "$1" "$LOG_FILE"; }

FAILURES=()
if [[ "$GRADLE_STATUS" -ne 0 ]]; then
    FAILURES+=("Gradle exited with status $GRADLE_STATUS")
fi
if grep_quiet_i 'No test functions were given'; then
    FAILURES+=("GameTest reported: No test functions were given")
fi
if grep_quiet_i 'You need to agree to the EULA'; then
    FAILURES+=("Server exited early because the EULA was not accepted")
fi
if grep_quiet_i 'required tests failed'; then
    FAILURES+=("GameTest reported failed required tests")
fi
if ! grep_quiet 'GAME TESTS COMPLETE'; then
    FAILURES+=("Missing success marker: GAME TESTS COMPLETE")
fi
if ! grep -qE 'All [1-9][0-9]* required tests passed :\)' "$LOG_FILE"; then
    FAILURES+=("Missing success marker: All <N> required tests passed :)")
fi

if [[ "${#FAILURES[@]}" -gt 0 ]]; then
    echo
    echo "GameTest run FAILED (${DURATION}s). Log: $LOG_FILE" >&2
    for failure in "${FAILURES[@]}"; do
        echo "  - $failure" >&2
    done
    echo "--- relevant log lines ---" >&2
    grep -iE 'GAME TESTS COMPLETE|required tests passed|required tests failed|No test functions|You need to agree to the EULA|BUILD (SUCCESSFUL|FAILED)|FAILURE: Build failed|error:|GameTestServer|LogTestReporter' "$LOG_FILE" | tail -n 40 >&2 || true
    exit 1
fi

echo
echo "GameTest run PASSED (${DURATION}s). Log: $LOG_FILE"
grep -E 'GAME TESTS COMPLETE|All [0-9]+ required tests passed :\)|optional tests failed' "$LOG_FILE" || true
exit 0
