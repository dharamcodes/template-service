#!/usr/bin/env bash
#
# Common utilities for Template Service CI/CD shell scripts.
#

set -Eeuo pipefail

# Resolve script directory and project root dynamically
COMMON_SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "${COMMON_SCRIPT_DIR}/../../.." && pwd)"
export PROJECT_ROOT

# Color codes for terminal output (disabled if not a tty)
if [[ -t 1 ]]; then
    COLOR_RESET="\033[0m"
    COLOR_INFO="\033[36m"
    COLOR_SUCCESS="\033[32m"
    COLOR_WARN="\033[33m"
    COLOR_ERROR="\033[31m"
else
    COLOR_RESET=""
    COLOR_INFO=""
    COLOR_SUCCESS=""
    COLOR_WARN=""
    COLOR_ERROR=""
fi

log_info() {
    printf "${COLOR_INFO}[%s] [INFO] %s${COLOR_RESET}\n" "$(date '+%Y-%m-%d %H:%M:%S')" "$*"
}

log_debug() {
    if [[ "${ACTIONS_STEP_DEBUG:-false}" == "true" || "${RUNNER_DEBUG:-0}" == "1" || "${CI_DEBUG:-false}" == "true" ]]; then
        printf "[%s] [DEBUG] %s\n" "$(date '+%Y-%m-%d %H:%M:%S')" "$*"
    fi
}

log_success() {
    printf "${COLOR_SUCCESS}[%s] [SUCCESS] %s${COLOR_RESET}\n" "$(date '+%Y-%m-%d %H:%M:%S')" "$*"
}

log_warn() {
    printf "${COLOR_WARN}[%s] [WARN] %s${COLOR_RESET}\n" "$(date '+%Y-%m-%d %H:%M:%S')" "$*" >&2
}

log_error() {
    printf "${COLOR_ERROR}[%s] [ERROR] %s${COLOR_RESET}\n" "$(date '+%Y-%m-%d %H:%M:%S')" "$*" >&2
}

# Gradle logging arguments (avoid global `set -x` so secrets in environment/arguments are never traced)
GRADLE_LOG_ARGS=("--console=plain" "--stacktrace")
if [[ "${ACTIONS_STEP_DEBUG:-false}" == "true" || "${RUNNER_DEBUG:-0}" == "1" || "${CI_DEBUG:-false}" == "true" ]]; then
    GRADLE_LOG_ARGS+=("--info")
fi
export GRADLE_LOG_ARGS

ensure_gradlew() {
    local gradlew="${PROJECT_ROOT}/gradlew"
    if [[ ! -f "${gradlew}" ]]; then
        log_error "Gradle wrapper script not found at ${gradlew}"
        exit 1
    fi
    if [[ ! -x "${gradlew}" ]]; then
        log_info "Making ${gradlew} executable..."
        chmod +x "${gradlew}"
    fi
}

resolve_expected_java_version() {
    local build_gradle="${PROJECT_ROOT}/build.gradle"
    local parsed=""
    if [[ -f "${build_gradle}" ]]; then
        parsed="$(sed -nE 's/.*JavaLanguageVersion\.of\(([0-9]+)\).*/\1/p' "${build_gradle}" | head -n 1)"
    fi
    printf '%s\n' "${parsed:-27}"
}

ensure_java_version() {
    local expected_version="${1:-$(resolve_expected_java_version)}"
    local require_compatible="${2:-false}"
    if ! command -v java >/dev/null 2>&1; then
        log_error "Java ${expected_version} is not installed or not in PATH."
        exit 1
    fi
    local java_ver
    java_ver="$(java -version 2>&1 | awk -F '"' '/version/ {print $2; exit}' | sed -E 's/^([0-9]+).*/\1/')"
    if [[ -z "${java_ver}" ]]; then
        log_error "Unable to determine active Java version from '$(command -v java)'."
        exit 1
    fi
    if [[ "${java_ver}" != "${expected_version}" ]]; then
        if [[ "${require_compatible}" == "true" ]] && (( java_ver < expected_version )); then
            log_error "Detected Java major version '${java_ver}', expected '${expected_version}'. Activate JDK ${expected_version} (e.g., 'sdk use java 27.0.1.1-open' or set JAVA_HOME) and retry."
            exit 1
        fi
        log_warn "Detected Java major version '${java_ver}', expected '${expected_version}'."
    else
        log_info "Java version ${java_ver} detected."
    fi
}
