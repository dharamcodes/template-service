#!/usr/bin/env bash
# ==============================================================================
# Template Service - Optimized Bruno API Regression Runner
#
# Executes the Bruno API regression suite across target environments:
#   - dev / local (default): Auto-detects local API (8083/8081) or bootstraps
#                            ephemeral MongoDB 7.0 + version-matched Boot JAR
#   - ci:                    Isolated MongoDB 7.0 TestContainer + fresh Boot JAR
#   - deploy:                Deployed Docker Compose API (http://localhost:8081)
#   - prod:                  Protected production target (requires --force-prod)
#
# Usage:
#   ./regression.sh [dev|local|ci|deploy|prod] [options]
# ==============================================================================

set -Eeuo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=.github/scripts/ci/common.sh
source "${ROOT_DIR}/.github/scripts/ci/common.sh"
# shellcheck source=deploy/lib/version.sh
source "${PROJECT_ROOT}/deploy/lib/version.sh"

SCRIPT_NAME="$(basename "$0")"
ENV_NAME="dev"
BASE_URL="${BASE_URL:-}"
MANAGEMENT_URL="${MANAGEMENT_URL:-}"
BASE_URL_EXPLICIT=false
MANAGEMENT_URL_EXPLICIT=false
USE_TESTCONTAINER=false
FORCE_BUILD_JAR="${FORCE_BUILD_JAR:-false}"
SKIP_BUILD_JAR=false
FORCE_PROD=false
KEEP_ALIVE=false
BAIL_ON_FAILURE=false
SUITE_TARGET="regression-test"
READY_TIMEOUT_SECONDS="${READY_TIMEOUT_SECONDS:-60}"
MONGO_IMAGE="${MONGO_IMAGE:-mongo:7.0}"

RUN_ID="${BRUNO_RUN_ID:-$(date +%s)_$$}"
ADMIN_USER_EXPLICIT=false
if [[ -n "${BRUNO_ADMIN_USER:-}" ]]; then
    ADMIN_USER="${BRUNO_ADMIN_USER}"
    ADMIN_USER_EXPLICIT=true
else
    ADMIN_USER="template_admin_${RUN_ID}"
fi
ADMIN_PASSWORD="${BRUNO_ADMIN_PASSWORD:-}"
ADMIN_EMAIL="admin_${RUN_ID}@example.com"
PRIMARY_USER="bruno_primary_${RUN_ID}"
PRIMARY_EMAIL="bruno_primary_${RUN_ID}@example.com"
SECONDARY_USER="bruno_secondary_${RUN_ID}"
SECONDARY_EMAIL="bruno_secondary_${RUN_ID}@example.com"
DISPOSABLE_USER="bruno_disposable_${RUN_ID}"
DISPOSABLE_EMAIL="bruno_disposable_${RUN_ID}@example.com"
ACCOUNT_EMAIL="acct_${RUN_ID}@example.com"
ACCOUNT_UPDATED_EMAIL="acct_upd_${RUN_ID}@example.com"

BRUNO_DIR="${PROJECT_ROOT}/bruno"
REPORT_DIR="${PROJECT_ROOT}/build/reports/bruno"
JUNIT_REPORT="${REPORT_DIR}/bruno-junit.xml"
HTML_REPORT="${REPORT_DIR}/bruno-report.html"
APP_LOG="${PROJECT_ROOT}/build/bruno-app.log"

CONTAINER_NAME="template-bruno-mongo-${RUN_ID}"
STARTED_CONTAINER_NAME=""
STARTED_DEPLOY_STACK=false
MONGO_DB="template_bruno_${RUN_ID}"
MONGO_PORT=""
APP_PORT=""
APP_PID=""
BOOT_JAR=""
START_EPOCH="$(date +%s)"
_JAVA_VERSION_CHECKED=false

show_help() {
    cat <<EOF
Usage: ./${SCRIPT_NAME} [environment] [options]

Environments:
  dev      Developer server or auto-bootstrapped isolated container (default)
  local    Alias for dev
  ci       Isolated MongoDB 7.0 TestContainer + fresh Boot JAR on ephemeral ports
  deploy   Target deployed Docker Compose stack (http://localhost:8081)
  prod     Target production API (requires explicit --force-prod safety acknowledgement)

Options:
  -e, --env <name>             Target environment: dev, local, ci, deploy, prod (default: dev)
  -u, --base-url <url>         Override API baseUrl
  -m, --management-url <url>   Override Actuator managementUrl
  -s, --suite <name>           Subset to execute: all (default) | auth | <folder-under-regression-test>
      --testcontainer          Force isolated MongoDB 7.0 + Boot JAR
      --build-jar              Force rebuild of executable Boot JAR before starting
      --skip-build             Reuse existing Boot JAR without staleness check
      --bail                   Stop immediately on the first failed Bruno request
      --keep-alive             Keep ephemeral MongoDB and Boot JAR running after completion
      --timeout <seconds>      App readiness wait timeout (default: 60)
      --force-prod             Explicitly allow running mutating regression suite against prod
  -h, --help                   Show this help message

Examples:
  ./${SCRIPT_NAME}                              # Auto-detect dev server or bootstrap locally
  ./${SCRIPT_NAME} ci                           # Full isolated TestContainer + Boot JAR run
  ./${SCRIPT_NAME} ci --suite auth --bail       # Fast auth-only smoke verification
  ./${SCRIPT_NAME} deploy                       # Run against Docker Compose stack (:8081)
  ./${SCRIPT_NAME} deploy --base-url https://staging.example.com
EOF
}

resolve_java_home() {
    if command -v java >/dev/null 2>&1 && java -version >/dev/null 2>&1; then
        return 0
    fi
    local candidates=(
        "${JAVA_HOME:-}"
        "${HOME}/.sdkman/candidates/java/current"
    )
    for candidate in "${candidates[@]}"; do
        if [[ -n "${candidate}" && -x "${candidate}/bin/java" ]]; then
            export JAVA_HOME="${candidate}"
            export PATH="${JAVA_HOME}/bin:${PATH}"
            log_info "Auto-configured JAVA_HOME=${JAVA_HOME}"
            return 0
        fi
    done
    log_error "Java $(resolve_expected_java_version) runtime not found in PATH or JAVA_HOME."
    exit 1
}

ensure_local_java() {
    resolve_java_home
    ensure_gradlew
    if [[ "${_JAVA_VERSION_CHECKED}" != "true" ]]; then
        ensure_java_version "$(resolve_expected_java_version)" "true"
        _JAVA_VERSION_CHECKED=true
    fi
}

parse_args() {
    local env_explicit=false
    [[ -n "${BASE_URL}" ]] && BASE_URL_EXPLICIT=true
    [[ -n "${MANAGEMENT_URL}" ]] && MANAGEMENT_URL_EXPLICIT=true

    local env_set_by_pos=false
    while [[ $# -gt 0 ]]; do
        case "$1" in
            -e|--env)
                [[ $# -lt 2 ]] && { log_error "Missing value for $1"; exit 1; }
                ENV_NAME="$2"
                env_explicit=true
                shift 2
                ;;
            --env=*)
                ENV_NAME="${1#*=}"
                env_explicit=true
                shift
                ;;
            -u|--base-url)
                [[ $# -lt 2 ]] && { log_error "Missing value for $1"; exit 1; }
                BASE_URL="$2"
                BASE_URL_EXPLICIT=true
                shift 2
                ;;
            --base-url=*)
                BASE_URL="${1#*=}"
                BASE_URL_EXPLICIT=true
                shift
                ;;
            -m|--management-url)
                [[ $# -lt 2 ]] && { log_error "Missing value for $1"; exit 1; }
                MANAGEMENT_URL="$2"
                MANAGEMENT_URL_EXPLICIT=true
                shift 2
                ;;
            --management-url=*)
                MANAGEMENT_URL="${1#*=}"
                MANAGEMENT_URL_EXPLICIT=true
                shift
                ;;
            -s|--suite)
                [[ $# -lt 2 ]] && { log_error "Missing value for $1"; exit 1; }
                configure_suite_target "$2"
                shift 2
                ;;
            --suite=*)
                configure_suite_target "${1#*=}"
                shift
                ;;
            --testcontainer|--with-testcontainer)
                USE_TESTCONTAINER=true
                shift
                ;;
            --build-jar)
                FORCE_BUILD_JAR=true
                shift
                ;;
            --skip-build)
                SKIP_BUILD_JAR=true
                shift
                ;;
            --bail)
                BAIL_ON_FAILURE=true
                shift
                ;;
            --keep-alive)
                KEEP_ALIVE=true
                shift
                ;;
            --force-prod)
                FORCE_PROD=true
                shift
                ;;
            --timeout)
                [[ $# -lt 2 ]] && { log_error "Missing value for $1"; exit 1; }
                READY_TIMEOUT_SECONDS="$2"
                shift 2
                ;;
            --timeout=*)
                READY_TIMEOUT_SECONDS="${1#*=}"
                shift
                ;;
            -h|--help)
                show_help
                exit 0
                ;;
            -*)
                log_error "Unknown option: $1"
                show_help
                exit 1
                ;;
            *)
                if [[ "${env_set_by_pos}" == "false" ]]; then
                    ENV_NAME="$1"
                    env_set_by_pos=true
                    env_explicit=true
                else
                    log_error "Unexpected positional argument: $1"
                    show_help
                    exit 1
                fi
                shift
                ;;
        esac
    done

    [[ -z "${ENV_NAME:-}" ]] && ENV_NAME="dev"
    ENV_NAME="$(printf '%s' "${ENV_NAME}" | tr '[:upper:]' '[:lower:]')"
    case "${ENV_NAME}" in
        dev|prod|local|ci|deploy)
            ;;
        *)
            log_error "Unsupported environment '${ENV_NAME}'. Expected one of: dev, local, ci, deploy, prod."
            show_help
            exit 1
            ;;
    esac

    if [[ ! "${READY_TIMEOUT_SECONDS}" =~ ^[1-9][0-9]*$ ]]; then
        log_error "--timeout / READY_TIMEOUT_SECONDS must be a positive integer (got '${READY_TIMEOUT_SECONDS}')."
        exit 1
    fi

    if [[ "${ENV_NAME}" == "prod" && "${FORCE_PROD}" != "true" ]]; then
        log_error "Refusing to execute mutating regression tests against 'prod' by default."
        log_error "Production deploys intentionally skip tests. Pass --force-prod only for controlled prod-like verification."
        exit 1
    fi

    if [[ -n "${BASE_URL}" ]]; then
        if [[ "${ENV_NAME}" == "prod" || ! "${BASE_URL}" =~ ^https?://(localhost|127\.0\.0\.1)(:[0-9]+)?(/.*)?$ ]]; then
            if [[ ! "${BASE_URL}" =~ ^https:// ]]; then
                log_error "Refusing plaintext HTTP '--base-url' (${BASE_URL}) for non-local or prod environment. Use https://."
                exit 1
            fi
        fi
    fi

    if [[ "${env_explicit}" == "false" ]]; then
        log_info "No environment specified. Defaulting to 'dev'."
    else
        log_info "Target environment: '${ENV_NAME}' | suite: '${SUITE_TARGET}'"
    fi

    if [[ "${ENV_NAME}" == "ci" ]]; then
        USE_TESTCONTAINER=true
    fi
}

configure_suite_target() {
    local requested="$1"
    requested="$(printf '%s' "${requested}" | tr '[:upper:]' '[:lower:]')"
    if [[ "${requested}" == "all" || "${requested}" == "regression-test" ]]; then
        SUITE_TARGET="regression-test"
        return 0
    fi
    if [[ ! "${requested}" =~ ^[a-z0-9_-]+$ ]]; then
        log_error "Invalid Bruno suite name '${requested}'."
        exit 1
    fi
    if [[ -d "${BRUNO_DIR}/regression-test/${requested}" ]]; then
        SUITE_TARGET="regression-test/${requested}"
        if [[ "${requested}" != "auth" ]]; then
            log_warn "Running partial suite '${SUITE_TARGET}' without 'auth' prerequisite; ensure tokens are supplied if required."
        fi
        return 0
    fi
    log_error "Unknown Bruno suite '${requested}'. Available: all, auth, account"
    exit 1
}

cleanup() {
    local exit_code=$?
    set +e
    if [[ "${KEEP_ALIVE}" == "true" ]]; then
        if [[ -n "${APP_PID}" || -n "${STARTED_CONTAINER_NAME}" ]]; then
            log_warn "--keep-alive active: leaving ephemeral resources running (APP_PID=${APP_PID:-none}, MONGO=${STARTED_CONTAINER_NAME:-none})."
        fi
        exit "${exit_code}"
    fi

    if [[ -n "${APP_PID}" ]] && kill -0 "${APP_PID}" >/dev/null 2>&1; then
        log_info "Cleaning up: stopping Spring Boot process (PID ${APP_PID})..."
        kill "${APP_PID}" >/dev/null 2>&1 || true
        for _ in $(seq 1 12); do
            kill -0 "${APP_PID}" >/dev/null 2>&1 || break
            sleep 0.5
        done
        kill -0 "${APP_PID}" >/dev/null 2>&1 && kill -9 "${APP_PID}" >/dev/null 2>&1 || true
        wait "${APP_PID}" >/dev/null 2>&1 || true
        log_success "Spring Boot process terminated."
    fi

    if [[ -n "${STARTED_CONTAINER_NAME}" ]] && command -v docker >/dev/null 2>&1; then
        if docker ps -a --format '{{.Names}}' 2>/dev/null | grep -qx "${STARTED_CONTAINER_NAME}"; then
            log_info "Cleaning up: removing MongoDB container (${STARTED_CONTAINER_NAME})..."
            docker rm -f "${STARTED_CONTAINER_NAME}" >/dev/null 2>&1 || true
            log_success "MongoDB container removed."
        fi
    fi

    if [[ "${STARTED_DEPLOY_STACK:-false}" == "true" ]]; then
        log_info "Cleaning up: tearing down auto-bootstrapped deploy stack..."
        (cd "${PROJECT_ROOT}" && ./deploy/deploy.sh down all) || true
        log_success "Deployed stack cleaned up."
    fi
    exit "${exit_code}"
}

trap cleanup EXIT INT TERM

is_port_in_use() {
    local host="${1:-127.0.0.1}"
    local port="$2"
    if command -v python3 >/dev/null 2>&1; then
        python3 -c 'import socket, sys; s=socket.socket(); res=s.connect_ex((sys.argv[1], int(sys.argv[2]))); s.close(); sys.exit(0 if res == 0 else 1)' "${host}" "${port}" 2>/dev/null
    elif command -v nc >/dev/null 2>&1; then
        nc -z "${host}" "${port}" >/dev/null 2>&1
    else
        return 1
    fi
}

pick_free_port() {
    local preferred="${1:-}"
    if [[ -n "${preferred}" ]] && ! is_port_in_use "127.0.0.1" "${preferred}"; then
        echo "${preferred}"
        return 0
    fi
    if command -v python3 >/dev/null 2>&1; then
        python3 -c 'import socket; s=socket.socket(); s.bind(("127.0.0.1", 0)); print(s.getsockname()[1]); s.close()'
    else
        echo "18083"
    fi
}

resolve_bru_command() {
    if [[ -x "${BRUNO_DIR}/node_modules/.bin/bru" ]]; then
        BRU_CMD=("${BRUNO_DIR}/node_modules/.bin/bru")
        return 0
    fi
    if command -v bru >/dev/null 2>&1; then
        BRU_CMD=("bru")
        return 0
    fi
    if [[ -f "${BRUNO_DIR}/package-lock.json" ]] && command -v npm >/dev/null 2>&1; then
        log_info "Installing pinned Bruno CLI from bruno/package-lock.json..."
        if (cd "${BRUNO_DIR}" && npm ci --ignore-scripts >/dev/null 2>&1); then
            if [[ -x "${BRUNO_DIR}/node_modules/.bin/bru" ]]; then
                BRU_CMD=("${BRUNO_DIR}/node_modules/.bin/bru")
                return 0
            fi
        fi
    fi
    log_error "Bruno CLI not found. Run '(cd bruno && npm ci --ignore-scripts)' or install 'bru'."
    exit 1
}

require_testcontainer_prerequisites() {
    if ! command -v docker >/dev/null 2>&1 || ! docker info >/dev/null 2>&1; then
        log_error "Docker daemon is not available. Start Docker before running '${ENV_NAME}' with TestContainer."
        exit 1
    fi
    ensure_local_java
    if ! command -v openssl >/dev/null 2>&1; then
        log_error "openssl is required to generate an ephemeral JWT secret."
        exit 1
    fi
    if ! docker image inspect "${MONGO_IMAGE}" >/dev/null 2>&1; then
        log_info "Pre-pulling MongoDB image (${MONGO_IMAGE})..."
        docker pull "${MONGO_IMAGE}" >/dev/null 2>&1 || true
    fi
}

start_mongo_container() {
    local preferred_port="${1:-}"
    local port_mapping="127.0.0.1::27017"

    if [[ -n "${preferred_port}" ]]; then
        if ! is_port_in_use "127.0.0.1" "${preferred_port}"; then
            port_mapping="127.0.0.1:${preferred_port}:27017"
        else
            log_warn "Port ${preferred_port} is already in use. Selecting dynamic port for MongoDB..."
        fi
    fi

    log_info "Starting MongoDB container (${MONGO_IMAGE}) as ${CONTAINER_NAME}..."
    docker run -d --name "${CONTAINER_NAME}" -p "${port_mapping}" "${MONGO_IMAGE}" >/dev/null
    STARTED_CONTAINER_NAME="${CONTAINER_NAME}"

    MONGO_PORT="$(docker port "${CONTAINER_NAME}" 27017/tcp | awk -F: '{print $NF}' | head -n1)"
    if [[ -z "${MONGO_PORT}" ]]; then
        log_error "Failed to resolve host port for MongoDB container ${CONTAINER_NAME}."
        exit 1
    fi

    log_info "Waiting for MongoDB container on 127.0.0.1:${MONGO_PORT}..."
    local deadline=$((SECONDS + 30))
    while (( SECONDS < deadline )); do
        if docker exec "${CONTAINER_NAME}" mongosh --quiet --eval "db.runCommand({ ping: 1 }).ok" "${MONGO_DB}" 2>/dev/null | grep -qx "1"; then
            log_success "MongoDB container ready on 127.0.0.1:${MONGO_PORT}/${MONGO_DB}."
            return 0
        fi
        sleep 0.5
    done

    log_error "MongoDB container failed to become ready within 30s."
    docker logs "${CONTAINER_NAME}" || true
    exit 1
}

is_jar_stale() {
    local jar_path="$1"
    [[ ! -f "${jar_path}" ]] && return 0
    local newer_source
    newer_source="$(find "${PROJECT_ROOT}/src/main" "${PROJECT_ROOT}/build.gradle" -type f -newer "${jar_path}" -print -quit 2>/dev/null || true)"
    [[ -n "${newer_source}" ]]
}

resolve_boot_jar() {
    ensure_local_java
    local current_version
    current_version="$(version_read_gradle "${PROJECT_ROOT}/build.gradle")"
    local expected_jar="${PROJECT_ROOT}/build/libs/template-service-${current_version}.jar"

    local needs_build=false
    if [[ "${FORCE_BUILD_JAR}" == "true" ]]; then
        needs_build=true
    elif [[ ! -f "${expected_jar}" ]]; then
        needs_build=true
    elif [[ "${SKIP_BUILD_JAR}" != "true" ]] && is_jar_stale "${expected_jar}"; then
        log_info "Detected source changes newer than $(basename "${expected_jar}"); rebuilding Boot JAR..."
        needs_build=true
    fi

    if [[ "${needs_build}" == "true" ]]; then
        log_info "Building executable Boot JAR (${current_version}) for Bruno regression suite..."
        (cd "${PROJECT_ROOT}" && ./gradlew bootJar -x test --no-daemon "${GRADLE_LOG_ARGS[@]}")
    fi

    BOOT_JAR="${expected_jar}"
    if [[ ! -f "${BOOT_JAR}" ]]; then
        log_error "Expected Boot JAR not found at ${BOOT_JAR}."
        exit 1
    fi
    log_info "Using Boot JAR: ${BOOT_JAR}"
}

start_isolated_application() {
    local preferred_port="${1:-}"
    if [[ -z "${APP_PORT}" ]]; then
        APP_PORT="${BRUNO_APP_PORT:-$(pick_free_port "${preferred_port}")}"
    fi
    local jwt_secret
    jwt_secret="$(openssl rand -base64 48 | tr -d '\n')"
    if [[ -z "${ADMIN_PASSWORD}" ]]; then
        ADMIN_PASSWORD="Adm1n_$(openssl rand -hex 12)"
    fi

    mkdir -p "$(dirname "${APP_LOG}")"
    log_info "Starting Spring Boot application on 127.0.0.1:${APP_PORT} (profile=dev)..."
    SPRING_PROFILES_ACTIVE="dev" \
        SERVER_PORT="${APP_PORT}" \
        MANAGEMENT_SERVER_PORT="${APP_PORT}" \
        SPRING_MONGODB_URI="mongodb://127.0.0.1:${MONGO_PORT}/${MONGO_DB}" \
        SPRING_MONGODB_DATABASE="${MONGO_DB}" \
        AUTH_RATE_LIMIT_MAX_REQUESTS="1000" \
        DEFAULT_ADMIN_ENABLED="true" \
        DEFAULT_ADMIN_USERNAME="${ADMIN_USER}" \
        DEFAULT_ADMIN_PASSWORD="${ADMIN_PASSWORD}" \
        DEFAULT_ADMIN_EMAIL="${ADMIN_EMAIL}" \
        JWT_SECRET="${jwt_secret}" \
        java --sun-misc-unsafe-memory-access=allow -jar "${BOOT_JAR}" >"${APP_LOG}" 2>&1 &
    APP_PID=$!

    BASE_URL="http://127.0.0.1:${APP_PORT}"
    MANAGEMENT_URL="${BASE_URL}"

    local health_url="${MANAGEMENT_URL}/actuator/health"
    local deadline=$((SECONDS + READY_TIMEOUT_SECONDS))
    while (( SECONDS < deadline )); do
        if ! kill -0 "${APP_PID}" >/dev/null 2>&1; then
            log_error "Spring Boot process exited prematurely. Tail of ${APP_LOG}:"
            tail -n 100 "${APP_LOG}" || true
            exit 1
        fi
        if curl -sf --max-time 2 "${health_url}" 2>/dev/null | grep -q '"status":"UP"'; then
            log_success "Application healthy at ${BASE_URL} (PID ${APP_PID})."
            return 0
        fi
        sleep 0.5
    done

    log_error "Application failed health check at ${health_url} within ${READY_TIMEOUT_SECONDS}s. Tail of ${APP_LOG}:"
    tail -n 100 "${APP_LOG}" || true
    exit 1
}

is_local_url() {
    local url="${1:-}"
    [[ "${url}" =~ ^https?://(localhost|127\.0\.0\.1)(:[0-9]+)?(/.*)?$ ]]
}

check_actuator_up() {
    local base="$1"
    local timeout_secs="${2:-2}"
    curl -sf --max-time "${timeout_secs}" "${base}/actuator/health" 2>/dev/null | grep -q '"status":"UP"'
}

resolve_vault_admin_credentials() {
    command -v docker >/dev/null 2>&1 || return 1
    command -v python3 >/dev/null 2>&1 || return 1
    [[ "$(docker inspect --format='{{.State.Running}}' template-openbao 2>/dev/null || echo 'false')" == "true" ]] || return 1

    # If template-service is running explicitly with Vault disabled, skip OpenBao lookup.
    if [[ "$(docker inspect --format='{{.State.Running}}' template-service 2>/dev/null || echo 'false')" == "true" ]]; then
        if docker inspect --format='{{range .Config.Env}}{{println .}}{{end}}' template-service 2>/dev/null | grep -qx 'SPRING_CLOUD_VAULT_ENABLED=false'; then
            return 1
        fi
    fi

    local keys_file="${PROJECT_ROOT}/deploy/.vault.dev.keys"
    [[ -f "${keys_file}" ]] || return 1

    local vault_token="" line key val
    while IFS= read -r line || [[ -n "${line}" ]]; do
        line="${line%$'\r'}"
        [[ -z "${line}" || "${line}" =~ ^[[:space:]]*# ]] && continue
        if [[ "${line}" =~ ^[[:space:]]*([A-Za-z_][A-Za-z0-9_]*)[[:space:]]*=[[:space:]]*(.*)$ ]]; then
            key="${BASH_REMATCH[1]}"
            val="${BASH_REMATCH[2]}"
            if [[ "${val}" =~ ^\"(.*)\"$ || "${val}" =~ ^\'(.*)\'$ ]]; then
                val="${BASH_REMATCH[1]}"
            fi
            if [[ "${key}" == "VAULT_ROOT_TOKEN" ]]; then
                vault_token="${val}"
                break
            fi
        fi
    done < "${keys_file}"
    [[ -n "${vault_token}" ]] || return 1

    local secret_json
    secret_json="$(BAO_TOKEN="${vault_token}" docker exec -e BAO_ADDR=http://127.0.0.1:8200 -e BAO_TOKEN template-openbao bao kv get -format=json secret/template-service/dev 2>/dev/null || true)"
    [[ -n "${secret_json}" ]] || return 1

    local parsed_user="" parsed_pass=""
    IFS=$'\t' read -r parsed_user parsed_pass <<< "$(printf '%s' "${secret_json}" | python3 -c '
import json, sys
try:
    data = json.load(sys.stdin).get("data", {}).get("data") or {}
    u = str(data.get("DEFAULT_ADMIN_USERNAME") or "")
    p = str(data.get("DEFAULT_ADMIN_PASSWORD") or "")
    if "\n" in u or "\r" in u or "\n" in p or "\r" in p:
        sys.exit(1)
    print(f"{u}\t{p}")
except Exception:
    sys.exit(1)
' 2>/dev/null || true)"

    if [[ -n "${parsed_pass}" ]]; then
        ADMIN_PASSWORD="${parsed_pass}"
        if [[ "${ADMIN_USER_EXPLICIT}" != "true" && -n "${parsed_user}" ]]; then
            ADMIN_USER="${parsed_user}"
        fi
        log_info "Loaded dev admin credentials (${ADMIN_USER}) from OpenBao (secret/template-service/dev)."
        return 0
    fi
    return 1
}

resolve_existing_admin_credentials() {
    if [[ -n "${ADMIN_PASSWORD}" ]]; then
        return 0
    fi
    if [[ "${ENV_NAME}" == "prod" || "${USE_TESTCONTAINER}" == "true" ]]; then
        return 0
    fi
    if ! is_local_url "${BASE_URL}"; then
        return 0
    fi

    if [[ -n "${DEFAULT_ADMIN_PASSWORD:-}" ]]; then
        ADMIN_PASSWORD="${DEFAULT_ADMIN_PASSWORD}"
        if [[ "${ADMIN_USER_EXPLICIT}" != "true" && -n "${DEFAULT_ADMIN_USERNAME:-}" ]]; then
            ADMIN_USER="${DEFAULT_ADMIN_USERNAME}"
        fi
        log_info "Using dev admin credentials (${ADMIN_USER}) from environment."
        return 0
    fi

    if resolve_vault_admin_credentials; then
        return 0
    fi

    local env_candidates=(
        "${PROJECT_ROOT}/deploy/.env.dev"
        "${PROJECT_ROOT}/.env.dev"
        "${PROJECT_ROOT}/.env"
        "${PROJECT_ROOT}/.env.properties"
    )
    local env_file line key val parsed_user parsed_pass
    for env_file in "${env_candidates[@]}"; do
        [[ -f "${env_file}" ]] || continue
        parsed_user=""
        parsed_pass=""
        while IFS= read -r line || [[ -n "${line}" ]]; do
            line="${line%$'\r'}"
            [[ -z "${line}" || "${line}" =~ ^[[:space:]]*# ]] && continue
            if [[ "${line}" =~ ^[[:space:]]*([A-Za-z_][A-Za-z0-9_]*)[[:space:]]*=[[:space:]]*(.*)$ ]]; then
                key="${BASH_REMATCH[1]}"
                val="${BASH_REMATCH[2]}"
                if [[ "${val}" =~ ^\"(.*)\"$ || "${val}" =~ ^\'(.*)\'$ ]]; then
                    val="${BASH_REMATCH[1]}"
                fi
                case "${key}" in
                    DEFAULT_ADMIN_USERNAME) parsed_user="${val}" ;;
                    DEFAULT_ADMIN_PASSWORD) parsed_pass="${val}" ;;
                esac
            fi
        done < "${env_file}"

        if [[ -n "${parsed_pass}" ]]; then
            ADMIN_PASSWORD="${parsed_pass}"
            if [[ "${ADMIN_USER_EXPLICIT}" != "true" && -n "${parsed_user}" ]]; then
                ADMIN_USER="${parsed_user}"
            fi
            log_info "Loaded dev admin credentials (${ADMIN_USER}) from ${env_file#"${PROJECT_ROOT}/"}."
            return 0
        fi
    done

    log_warn "BRUNO_ADMIN_PASSWORD is not set and no dev admin password was found in deploy/.env.dev or .env.dev; admin-only tests may fail."
}

prepare_local_target() {
    local is_running=false
    local detected_management_url=""

    if [[ -z "${BASE_URL}" ]]; then
        if check_actuator_up "http://localhost:8083" 1; then
            BASE_URL="http://localhost:8083"
            detected_management_url="${BASE_URL}"
            is_running=true
        elif check_actuator_up "http://localhost:8081" 1; then
            BASE_URL="http://localhost:8081"
            detected_management_url="${BASE_URL}"
            is_running=true
            log_info "Detected running local server on port 8081, using ${BASE_URL}."
        elif check_actuator_up "http://localhost:8082" 1 && is_port_in_use "127.0.0.1" "8081"; then
            BASE_URL="http://localhost:8081"
            detected_management_url="http://localhost:8082"
            is_running=true
            log_info "Detected running local server on port 8081 with dedicated management port 8082."
        fi
    else
        if check_actuator_up "${BASE_URL}" 2; then
            detected_management_url="${BASE_URL}"
            is_running=true
        elif [[ "${MANAGEMENT_URL_EXPLICIT}" == "true" ]] && check_actuator_up "${MANAGEMENT_URL}" 2; then
            is_running=true
        elif [[ "${MANAGEMENT_URL_EXPLICIT}" != "true" && "${BASE_URL}" =~ ^https?://(localhost|127\.0\.0\.1):8081/?$ ]] && check_actuator_up "http://localhost:8082" 2; then
            detected_management_url="http://localhost:8082"
            is_running=true
        fi
    fi

    if [[ "${is_running}" == "true" ]]; then
        if [[ "${MANAGEMENT_URL_EXPLICIT}" != "true" ]]; then
            MANAGEMENT_URL="${detected_management_url:-${BASE_URL}}"
        fi
        resolve_existing_admin_credentials
        log_success "Targeting existing local server (API: ${BASE_URL}, Actuator: ${MANAGEMENT_URL})."
        return 0
    fi

    log_info "No active local server detected. Bootstrapping local environment automatically..."

    local mongo_running=false
    if is_port_in_use "127.0.0.1" "27017"; then
        if command -v mongosh >/dev/null 2>&1; then
            if mongosh "mongodb://127.0.0.1:27017/template" --quiet --eval "db.runCommand({ ping: 1 }).ok" 2>/dev/null | grep -qx "1"; then
                mongo_running=true
            fi
        else
            mongo_running=true
        fi
    fi

    if [[ "${mongo_running}" == "true" ]]; then
        log_info "Detected existing MongoDB running on 127.0.0.1:27017."
        MONGO_PORT="27017"
        MONGO_DB="template"
    else
        log_info "MongoDB is not running locally. Starting ephemeral MongoDB container..."
        require_testcontainer_prerequisites
        start_mongo_container "27017"
    fi

    resolve_boot_jar
    start_isolated_application "8083"
    log_success "Local environment ready (API: ${BASE_URL}, MongoDB: 127.0.0.1:${MONGO_PORT}/${MONGO_DB})."
}

prepare_deploy_target() {
    if [[ -z "${BASE_URL}" ]]; then
        BASE_URL="http://localhost:8081"
    fi
    if [[ "${MANAGEMENT_URL_EXPLICIT}" != "true" ]]; then
        if curl -sf --max-time 2 "${BASE_URL}/actuator/health" 2>/dev/null | grep -q '"status":"UP"'; then
            MANAGEMENT_URL="${BASE_URL}"
        elif curl -sf --max-time 2 "http://localhost:8082/actuator/health" 2>/dev/null | grep -q '"status":"UP"'; then
            MANAGEMENT_URL="http://localhost:8082"
        else
            MANAGEMENT_URL="${BASE_URL}"
        fi
    fi

    local health_url="${MANAGEMENT_URL}/actuator/health"
    local healthy=false
    log_info "Checking deployed stack readiness at ${health_url}..."
    for _ in $(seq 1 3); do
        if curl -sf --max-time 2 "${health_url}" 2>/dev/null | grep -q '"status":"UP"'; then
            healthy=true
            break
        fi
        sleep 1
    done

    if [[ "${healthy}" != "true" && "${BASE_URL_EXPLICIT}" == "false" && "${ENV_NAME}" != "prod" ]]; then
        if command -v docker >/dev/null 2>&1 && docker info >/dev/null 2>&1; then
            log_info "Deployed stack not running. Bootstrapping dev stack via deploy/deploy.sh --dev --yes --skip-tests..."
            (cd "${PROJECT_ROOT}" && ./deploy/deploy.sh --dev --yes --skip-tests)
            STARTED_DEPLOY_STACK=true
            if [[ "${MANAGEMENT_URL_EXPLICIT}" != "true" ]] && curl -sf --max-time 3 "http://localhost:8082/actuator/health" 2>/dev/null | grep -q '"status":"UP"'; then
                MANAGEMENT_URL="http://localhost:8082"
                health_url="${MANAGEMENT_URL}/actuator/health"
                healthy=true
            elif curl -sf --max-time 3 "${health_url}" 2>/dev/null | grep -q '"status":"UP"'; then
                healthy=true
            fi
        fi
    fi

    if [[ "${healthy}" != "true" ]]; then
        log_error "Deployed application is not healthy at ${health_url}."
        log_error "Ensure your deployment is running (e.g. './deploy.sh --dev') or pass '--base-url <url>'."
        exit 1
    fi
    log_success "Deployed application healthy (API: ${BASE_URL}, Actuator: ${MANAGEMENT_URL})."
    resolve_existing_admin_credentials
}

run_bruno_suite() {
    mkdir -p "${REPORT_DIR}"
    local bruno_env="${ENV_NAME}"
    if [[ ! -f "${BRUNO_DIR}/environments/${bruno_env}.bru" ]]; then
        bruno_env="dev"
    fi
    log_info "Executing Bruno regression suite [env=${bruno_env}, target=${SUITE_TARGET}] against ${BASE_URL}..."

    local bru_args=(
        "run" "${SUITE_TARGET}" "-r"
        "--env" "${bruno_env}"
        "--sandbox=developer"
        "--env-var" "baseUrl=${BASE_URL}"
        "--env-var" "managementUrl=${MANAGEMENT_URL}"
        "--env-var" "runId=${RUN_ID}"
        "--env-var" "adminUser=${ADMIN_USER}"
        "--env-var" "adminPassword=${ADMIN_PASSWORD}"
        "--env-var" "primaryUser=${PRIMARY_USER}"
        "--env-var" "primaryEmail=${PRIMARY_EMAIL}"
        "--env-var" "secondaryUser=${SECONDARY_USER}"
        "--env-var" "secondaryEmail=${SECONDARY_EMAIL}"
        "--env-var" "disposableUser=${DISPOSABLE_USER}"
        "--env-var" "disposableEmail=${DISPOSABLE_EMAIL}"
        "--env-var" "accountEmail=${ACCOUNT_EMAIL}"
        "--env-var" "accountUpdatedEmail=${ACCOUNT_UPDATED_EMAIL}"
        "--reporter-skip-all-headers"
        "--reporter-junit" "${JUNIT_REPORT}"
    )
    if [[ "${ENV_NAME}" != "prod" && "${ENV_NAME}" != "deploy" ]]; then
        bru_args+=("--reporter-html" "${HTML_REPORT}")
    fi
    if [[ "${BAIL_ON_FAILURE}" == "true" ]]; then
        bru_args+=("--bail")
    fi

    local bru_status=0
    (
        cd "${BRUNO_DIR}"
        set +e
        "${BRU_CMD[@]}" "${bru_args[@]}" 2>&1 \
            | tee "${REPORT_DIR}/bruno-output.txt" \
            | python3 "${PROJECT_ROOT}/.github/scripts/ci/format-bruno-summary.py"
        exit "${PIPESTATUS[0]}"
    ) || bru_status=$?

    local elapsed=$(( $(date +%s) - START_EPOCH ))
    if (( bru_status != 0 )); then
        log_error "Bruno regression suite FAILED (exit=${bru_status}) after ${elapsed}s. Output: ${REPORT_DIR}/bruno-output.txt"
        exit "${bru_status}"
    fi
    log_success "Bruno regression suite [env=${bruno_env}, target=${SUITE_TARGET}] passed in ${elapsed}s! Report: ${JUNIT_REPORT}"
}

main() {
    parse_args "$@"
    resolve_bru_command

    if [[ "${USE_TESTCONTAINER}" == "true" ]]; then
        require_testcontainer_prerequisites
        start_mongo_container
        resolve_boot_jar
        start_isolated_application
    elif [[ "${ENV_NAME}" == "dev" || "${ENV_NAME}" == "local" ]]; then
        prepare_local_target
    else
        prepare_deploy_target
    fi

    run_bruno_suite
}

main "$@"
