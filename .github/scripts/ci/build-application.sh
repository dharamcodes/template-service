#!/usr/bin/env bash
#
# Builds and validates the executable Spring Boot application JAR.
#

set -Eeuo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=.github/scripts/ci/common.sh
source "${SCRIPT_DIR}/common.sh"

cd "${PROJECT_ROOT}"

log_info "=== Building Spring Boot Application ==="

ensure_gradlew

log_info "Compiling and packaging executable JAR..."
"${PROJECT_ROOT}/gradlew" bootJar -x test "${GRADLE_LOG_ARGS[@]}"

BUILD_LIBS="${PROJECT_ROOT}/build/libs"
JAR_FILE=$(find "${BUILD_LIBS}" -name "template-service-*.jar" ! -name "*-plain.jar" | head -n 1 || true)

if [[ -z "${JAR_FILE}" || ! -f "${JAR_FILE}" ]]; then
    log_error "Executable JAR artifact was not produced in ${BUILD_LIBS}."
    exit 1
fi

JAR_SIZE=$(du -h "${JAR_FILE}" | cut -f1)
log_success "Executable JAR built successfully:"
log_info "  Location: ${JAR_FILE}"
log_info "  Size:     ${JAR_SIZE}"

# Verify JAR contains Spring Boot classes
if command -v jar >/dev/null 2>&1; then
    log_info "Validating JAR manifest and internal structure..."
    if jar tf "${JAR_FILE}" | grep -q "BOOT-INF/classes/com/example/app/Application.class"; then
        log_success "JAR verification confirmed valid Spring Boot structure."
    else
        log_error "JAR does not contain expected application entrypoint class."
        exit 1
    fi
fi
