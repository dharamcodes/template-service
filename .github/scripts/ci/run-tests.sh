#!/usr/bin/env bash
#
# Runs automated tests and JaCoCo coverage verification.
#

set -Eeuo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=.github/scripts/ci/common.sh
source "${SCRIPT_DIR}/common.sh"

cd "${PROJECT_ROOT}"

log_info "=== Running Automated Test Suite ==="

ensure_gradlew

TEST_TASKS=("test" "jacocoTestReport" "jacocoTestCoverageVerification")

log_info "Executing Gradle tasks: ${TEST_TASKS[*]}"
if "${PROJECT_ROOT}/gradlew" "${TEST_TASKS[@]}" "${GRADLE_LOG_ARGS[@]}"; then
    log_success "All tests and coverage verification completed successfully."
else
    log_error "Test suite or coverage verification failed."
    exit 1
fi

REPORTS_DIR="${PROJECT_ROOT}/build/reports"
if [[ -d "${REPORTS_DIR}/tests/test" ]]; then
    log_info "Test report: ${REPORTS_DIR}/tests/test/index.html"
fi
if [[ -d "${REPORTS_DIR}/jacoco/test/html" ]]; then
    log_info "JaCoCo coverage report: ${REPORTS_DIR}/jacoco/test/html/index.html"
fi
