#!/usr/bin/env bash
#
# Runs code quality, static formatting, and style checks via Spotless.
#

set -Eeuo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=.github/scripts/ci/common.sh
source "${SCRIPT_DIR}/common.sh"

cd "${PROJECT_ROOT}"

FIX_MODE="false"

for arg in "$@"; do
    case "${arg}" in
        --fix)
            FIX_MODE="true"
            ;;
        --help|-h)
            echo "Usage: $0 [--fix]"
            echo "  --fix    Automatically apply Spotless formatting fixes"
            exit 0
            ;;
        *)
            log_error "Unknown option: ${arg}"
            exit 1
            ;;
    esac
done

ensure_gradlew

if [[ "${FIX_MODE}" == "true" ]]; then
    log_info "Applying Spotless formatting fixes..."
    "${PROJECT_ROOT}/gradlew" spotlessApply "${GRADLE_LOG_ARGS[@]}"
    log_success "Spotless formatting applied."
else
    log_info "Checking code formatting and style compliance with Spotless..."
    if ! "${PROJECT_ROOT}/gradlew" spotlessCheck "${GRADLE_LOG_ARGS[@]}"; then
        log_error "Spotless check failed. Run '$0 --fix' or './gradlew spotlessApply' to format code."
        exit 1
    fi
    log_success "Spotless code quality checks passed."
fi
