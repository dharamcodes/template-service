#!/usr/bin/env bash
# ==============================================================================
# Template Service - Production-Grade Modular Deployment & Release Orchestrator
#
# Manages independent, selected, or full-stack pod deployments across:
#   - mongo       (template-mongodb  / deploy/compose-mongo.yml)
#   - app         (template-service      / deploy/compose-app.yml)
#   - prometheus  (prometheus        / deploy/compose-prometheus.yml)
#   - grafana     (grafana           / deploy/compose-grafana.yml)
#
# Key Capabilities:
#   - Profile-aware lifecycles: --dev (SNAPSHOT + full test gate) vs
#     --prod (release SemVer --major|--minor|--patch, tests skipped)
#   - Single, selected, or all pod orchestration (--pod / --pods / --all / --select)
#   - Production secret hygiene checks, per-pod readiness probes & auto-rollback
#   - Dry-run planning (--dry-run) and SemVer inspection (./deploy.sh version)
# ==============================================================================

set -Eeuo pipefail

SOURCE="${BASH_SOURCE[0]}"
while [[ -L "${SOURCE}" ]]; do
    DIR="$(cd -P "$(dirname "${SOURCE}")" && pwd)"
    SOURCE="$(readlink "${SOURCE}")"
    [[ "${SOURCE}" != /* ]] && SOURCE="${DIR}/${SOURCE}"
done
SCRIPT_DIR="$(cd -P "$(dirname "${SOURCE}")" && pwd)"
PROJECT_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
BUILD_GRADLE="${PROJECT_ROOT}/build.gradle"

# ANSI color codes (auto-disabled when stdout is not a TTY)
if [[ -t 1 ]]; then
    readonly COLOR_RESET="\033[0m"
    readonly COLOR_GREEN="\033[1;32m"
    readonly COLOR_YELLOW="\033[1;33m"
    readonly COLOR_RED="\033[1;31m"
    readonly COLOR_BLUE="\033[1;34m"
    readonly COLOR_CYAN="\033[1;36m"
else
    readonly COLOR_RESET=""
    readonly COLOR_GREEN=""
    readonly COLOR_YELLOW=""
    readonly COLOR_RED=""
    readonly COLOR_BLUE=""
    readonly COLOR_CYAN=""
fi

log_info() {
    printf "${COLOR_CYAN}[%s] [INFO]${COLOR_RESET} %s\n" "$(date '+%H:%M:%S')" "$*"
}

log_success() {
    printf "${COLOR_GREEN}[%s] [SUCCESS]${COLOR_RESET} %s\n" "$(date '+%H:%M:%S')" "$*"
}

log_warn() {
    printf "${COLOR_YELLOW}[%s] [WARN]${COLOR_RESET} %s\n" "$(date '+%H:%M:%S')" "$*" >&2
}

log_error() {
    printf "${COLOR_RED}[%s] [ERROR]${COLOR_RESET} %s\n" "$(date '+%H:%M:%S')" "$*" >&2
}

# shellcheck source=deploy/lib/version.sh
source "${SCRIPT_DIR}/lib/version.sh"

# Compose file registry
readonly COMPOSE_VAULT="${SCRIPT_DIR}/compose-vault.yml"
readonly COMPOSE_MONGO="${SCRIPT_DIR}/compose-mongo.yml"
readonly COMPOSE_APP="${SCRIPT_DIR}/compose-app.yml"
readonly COMPOSE_APP_DEV="${SCRIPT_DIR}/compose-app-dev.yml"
readonly COMPOSE_PROM="${SCRIPT_DIR}/compose-prometheus.yml"
readonly COMPOSE_GRAFANA="${SCRIPT_DIR}/compose-grafana.yml"
readonly NETWORK_EDGE="template-edge-net"
readonly NETWORK_DB="template-db-net"
readonly NETWORK_MONITORING="template-monitoring-net"
readonly NETWORK_VAULT="template-vault-net"
readonly CANONICAL_PODS=("vault" "mongo" "app" "prometheus" "grafana")
readonly DEFAULT_PODS=("mongo" "app" "prometheus" "grafana")
readonly DEFAULT_SHARED_ADMIN_USER="admin0001"

# Global CLI state
DRY_RUN=false
AUTO_YES=false
ALLOW_DEFAULT_SECRETS=false
ALLOW_DIRTY=false
SYNC_MONGO_AUTH=false
NO_ROLLBACK=false
SKIP_TESTS=false
NEXT_SNAPSHOT=false
INTERACTIVE_POD_SELECT=false
VAULT_EXPLICIT_DISABLE=false
USE_VAULT=false
HEALTH_TIMEOUT_SECONDS="${HEALTH_TIMEOUT_SECONDS:-90}"
ROLLBACK_IMAGE_TAG=""
SELECTED_PODS=()

# ==============================================================================
# Environment, Prerequisites & Java/Gradle Resolution
# ==============================================================================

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
    log_error "Java 27 runtime not found in PATH or JAVA_HOME."
    exit 1
}

ensure_gradlew() {
    local gradlew="${PROJECT_ROOT}/gradlew"
    if [[ ! -f "${gradlew}" ]]; then
        log_error "Gradle wrapper not found at ${gradlew}"
        exit 1
    fi
    if [[ ! -x "${gradlew}" ]]; then
        chmod +x "${gradlew}" 2>/dev/null || true
    fi
}

require_docker_prerequisites() {
    if [[ "${DRY_RUN}" == "true" ]]; then
        return 0
    fi
    if ! command -v docker >/dev/null 2>&1; then
        log_error "Docker CLI is not installed or not in PATH."
        exit 1
    fi
    if ! docker info >/dev/null 2>&1; then
        log_error "Docker daemon is not reachable. Start Docker before deploying."
        exit 1
    fi
    if ! docker compose version >/dev/null 2>&1; then
        log_error "Docker Compose v2 plugin ('docker compose') is required."
        exit 1
    fi
}

ensure_network() {
    if [[ "${DRY_RUN}" == "true" ]]; then
        log_info "[DRY-RUN] Would ensure segmented Docker networks (${NETWORK_EDGE}, ${NETWORK_DB}, ${NETWORK_MONITORING}, ${NETWORK_VAULT}) exist"
        return 0
    fi
    if ! docker network inspect "${NETWORK_EDGE}" >/dev/null 2>&1; then
        log_info "Creating Docker edge bridge network '${NETWORK_EDGE}'..."
        docker network create "${NETWORK_EDGE}" >/dev/null
    fi
    if ! docker network inspect "${NETWORK_DB}" >/dev/null 2>&1; then
        log_info "Creating internal Docker DB network '${NETWORK_DB}'..."
        docker network create --internal "${NETWORK_DB}" >/dev/null
    fi
    if ! docker network inspect "${NETWORK_MONITORING}" >/dev/null 2>&1; then
        log_info "Creating internal Docker monitoring network '${NETWORK_MONITORING}'..."
        docker network create --internal "${NETWORK_MONITORING}" >/dev/null
    fi
    if ! docker network inspect "${NETWORK_VAULT}" >/dev/null 2>&1; then
        log_info "Creating internal Docker Vault network '${NETWORK_VAULT}'..."
        docker network create --internal "${NETWORK_VAULT}" >/dev/null
    fi
}

validate_positive_int() {
    local name="$1"
    local value="$2"
    if [[ ! "${value}" =~ ^[1-9][0-9]*$ ]]; then
        log_error "${name} must be a positive integer (got '${value}')."
        exit 1
    fi
}

load_env_file_safely() {
    local env_file="$1"
    if [[ ! -O "${env_file}" ]]; then
        log_error "Refusing to load ${env_file}: file is not owned by the current user."
        exit 1
    fi
    local perms
    perms="$(stat -f '%Lp' "${env_file}" 2>/dev/null || stat -c '%a' "${env_file}" 2>/dev/null || echo '644')"
    if [[ "${perms}" =~ [2367]$ || "${perms}" =~ [2367][0-7]$ ]]; then
        log_error "Refusing to load ${env_file}: group/world-writable permissions (${perms}). Run 'chmod 600 ${env_file}'."
        exit 1
    fi

    local line key val
    while IFS= read -r line || [[ -n "${line}" ]]; do
        line="${line%$'\r'}"
        [[ -z "${line}" || "${line}" =~ ^[[:space:]]*# ]] && continue
        if [[ ! "${line}" =~ ^([A-Z][A-Z0-9_]*)=(.*)$ ]]; then
            log_error "Invalid syntax in ${env_file}; refusing shell evaluation."
            exit 1
        fi
        key="${BASH_REMATCH[1]}"
        val="${BASH_REMATCH[2]}"
        if [[ "${val}" =~ ^\"(.*)\"$ || "${val}" =~ ^\'(.*)\'$ ]]; then
            val="${BASH_REMATCH[1]}"
        fi
        case "${key}" in
            SPRING_PROFILES_ACTIVE|SPRING_MONGODB_URI|SPRING_MONGODB_DATABASE|MONGODB_DATABASE|\
            APP_IMAGE|APP_PORT|APP_BIND_HOST|APP_MEMORY_LIMIT|MANAGEMENT_SERVER_PORT|GIT_SHA|\
            APP_SECURITY_CORS_ALLOWED_ORIGINS|\
            MONGO_ROOT_USER|MONGO_ROOT_PASSWORD|MONGO_APP_USER|MONGO_APP_PASSWORD|MONGO_MEMORY_LIMIT|\
            JWT_SECRET|AUTH_RATE_LIMIT_MAX_REQUESTS|DEFAULT_ADMIN_ENABLED|DEFAULT_ADMIN_USERNAME|DEFAULT_ADMIN_PASSWORD|DEFAULT_ADMIN_EMAIL|DEFAULT_ADMIN_SYNC_PASSWORD|\
            PROMETHEUS_BIND_HOST|PROMETHEUS_MEMORY_LIMIT|GF_ADMIN_USER|GF_ADMIN_PASSWORD|GRAFANA_MEMORY_LIMIT|\
            VAULT_BIND_HOST|VAULT_PORT|VAULT_MEMORY_LIMIT|SPRING_CLOUD_VAULT_ENABLED|SPRING_CLOUD_VAULT_URI|SPRING_CLOUD_VAULT_FAIL_FAST|\
            VAULT_ROLE_ID|VAULT_SECRET_ID|VAULT_UNSEAL_KEY_1|VAULT_UNSEAL_KEY_2|VAULT_UNSEAL_KEY_3|VAULT_ROOT_TOKEN|VAULT_UI_USER|VAULT_UI_PASSWORD|\
            JDK_JAVA_OPTIONS|JAVA_OPTS|HEALTH_TIMEOUT_SECONDS)
                export "${key}=${val}"
                ;;
            *)
                log_warn "Ignoring non-allowlisted key '${key}' in ${env_file}."
                ;;
        esac
    done < "${env_file}"
}

load_base_env_defaults() {
    local profile="${1:-prod}"
    local env_locations=(
        "${SCRIPT_DIR}/.env.${profile}"
        "${PROJECT_ROOT}/.env.${profile}"
    )

    local env_file
    for env_file in "${env_locations[@]}"; do
        if [[ -f "${env_file}" ]]; then
            log_info "Loading environment variables safely from ${env_file}..."
            load_env_file_safely "${env_file}"
            break
        fi
    done

    export APP_IMAGE="${APP_IMAGE:-template-service}"
    export APP_PORT="${APP_PORT:-8081}"
    export APP_BIND_HOST="${APP_BIND_HOST:-127.0.0.1}"
    export MANAGEMENT_SERVER_PORT="${MANAGEMENT_SERVER_PORT:-8082}"
    export MONGODB_DATABASE="${MONGODB_DATABASE:-template}"
    export VAULT_BIND_HOST="${VAULT_BIND_HOST:-127.0.0.1}"
    export VAULT_PORT="${VAULT_PORT:-8200}"
    export GIT_SHA="${GIT_SHA:-$(git -C "${PROJECT_ROOT}" rev-parse --short HEAD 2>/dev/null || echo 'unknown')}"
    export DOCKER_BUILDKIT=1
    export COMPOSE_DOCKER_CLI_BUILD=1
    export COMPOSE_IGNORE_ORPHANS=true
}

finalize_env_for_profile() {
    local profile="${1:-prod}"
    local persist_dev_env="${2:-false}"

    if [[ "${profile}" == "dev" && "${persist_dev_env}" == "true" && "${DRY_RUN}" != "true" && ! -f "${SCRIPT_DIR}/.env.dev" && ! -f "${PROJECT_ROOT}/.env.dev" ]]; then
        log_info "No deploy/.env.dev found; generating one (chmod 600) so MongoDB and dev admin credentials stay consistent across runs..."
        cmd_init_env "dev" "false"
        load_env_file_safely "${SCRIPT_DIR}/.env.dev"
    fi

    if [[ "${profile}" == "prod" ]]; then
        export SPRING_PROFILES_ACTIVE="prod"
        export DEFAULT_ADMIN_ENABLED="${DEFAULT_ADMIN_ENABLED:-false}"
        export AUTH_RATE_LIMIT_MAX_REQUESTS="${AUTH_RATE_LIMIT_MAX_REQUESTS:-30}"
        export MONGO_ROOT_USER="${MONGO_ROOT_USER:-${DEFAULT_SHARED_ADMIN_USER}}"
        export MONGO_APP_USER="${MONGO_APP_USER:-template_app}"
        export GF_ADMIN_USER="${GF_ADMIN_USER:-${DEFAULT_SHARED_ADMIN_USER}}"
        validate_prod_secrets
    else
        export SPRING_PROFILES_ACTIVE="dev"
        export AUTH_RATE_LIMIT_MAX_REQUESTS="${AUTH_RATE_LIMIT_MAX_REQUESTS:-1000}"
        export MONGO_ROOT_USER="${MONGO_ROOT_USER:-${DEFAULT_SHARED_ADMIN_USER}}"
        export MONGO_ROOT_PASSWORD="${MONGO_ROOT_PASSWORD:-$(generate_strong_secret 24)}"
        export MONGO_APP_USER="${MONGO_APP_USER:-template_app}"
        export MONGO_APP_PASSWORD="${MONGO_APP_PASSWORD:-$(generate_strong_secret 24)}"
        export SPRING_MONGODB_URI="${SPRING_MONGODB_URI:-mongodb://${MONGO_APP_USER}:${MONGO_APP_PASSWORD}@template-mongodb:27017/${MONGODB_DATABASE:-template}?authSource=${MONGODB_DATABASE:-template}}"
        export GF_ADMIN_USER="${GF_ADMIN_USER:-${DEFAULT_SHARED_ADMIN_USER}}"
        export GF_ADMIN_PASSWORD="${GF_ADMIN_PASSWORD:-$(generate_strong_secret 24)}"
        export JWT_SECRET="${JWT_SECRET:-$(generate_base64_secret 48)}"
        export DEFAULT_ADMIN_ENABLED="${DEFAULT_ADMIN_ENABLED:-true}"
        export DEFAULT_ADMIN_USERNAME="${DEFAULT_ADMIN_USERNAME:-${DEFAULT_SHARED_ADMIN_USER}}"
        export DEFAULT_ADMIN_PASSWORD="${DEFAULT_ADMIN_PASSWORD:-DevAdm1n$(generate_strong_secret 18)}"
        export DEFAULT_ADMIN_EMAIL="${DEFAULT_ADMIN_EMAIL:-dev-admin@example.com}"
    fi
}

load_env_files() {
    local profile="${1:-prod}"
    local persist_dev_env="${2:-false}"
    load_base_env_defaults "${profile}"
    finalize_env_for_profile "${profile}" "${persist_dev_env}"
}

generate_base64_secret() {
    local bytes="${1:-48}"
    if command -v openssl >/dev/null 2>&1; then
        openssl rand -base64 "${bytes}" | tr -d '\n'
    else
        head -c "${bytes}" /dev/urandom | base64 | tr -d '\n'
    fi
}

generate_strong_secret() {
    local bytes="${1:-32}"
    if command -v openssl >/dev/null 2>&1; then
        openssl rand -base64 "$((bytes * 2))" | tr -dc 'A-Za-z0-9' | cut -c1-"${bytes}"
    else
        local chunk
        chunk="$(dd if=/dev/urandom bs="$((bytes * 4))" count=1 2>/dev/null | LC_ALL=C tr -dc 'A-Za-z0-9')"
        printf '%s' "${chunk:0:${bytes}}"
    fi
}

cmd_init_env() {
    local profile="${1:-prod}"
    local target_file="${SCRIPT_DIR}/.env.${profile}"
    local force_overwrite="${2:-false}"

    if [[ -f "${target_file}" && "${force_overwrite}" != "true" ]]; then
        log_warn "Environment file already exists: ${target_file} (pass --force to overwrite)."
        return 0
    fi

    local jwt_secret mongo_root_pass mongo_app_pass gf_pass dev_admin_pass
    jwt_secret="$(generate_base64_secret 48)"
    mongo_root_pass="$(generate_strong_secret 32)"
    mongo_app_pass="$(generate_strong_secret 32)"
    gf_pass="$(generate_strong_secret 32)"
    dev_admin_pass="DevAdm1n$(generate_strong_secret 18)"

    if [[ "${DRY_RUN}" == "true" ]]; then
        log_info "[DRY-RUN] Would generate ${target_file} (chmod 600) with strong cryptographic secrets"
        return 0
    fi

    umask 077
    cat > "${target_file}" <<EOF
# Auto-generated by deploy.sh init-env ($(date '+%Y-%m-%d %H:%M:%S'))
# Protected by .gitignore — never commit real secrets!
SPRING_PROFILES_ACTIVE=${profile}
APP_IMAGE=template-service
APP_BIND_HOST=127.0.0.1
APP_PORT=8081
MANAGEMENT_SERVER_PORT=8082
APP_MEMORY_LIMIT=1G
AUTH_RATE_LIMIT_MAX_REQUESTS=$( [[ "${profile}" == "dev" ]] && echo '1000' || echo '30' )
DEFAULT_ADMIN_ENABLED=$( [[ "${profile}" == "dev" ]] && echo 'true' || echo 'false' )
$( [[ "${profile}" == "dev" ]] && printf 'DEFAULT_ADMIN_USERNAME=%s\nDEFAULT_ADMIN_PASSWORD=%s\nDEFAULT_ADMIN_EMAIL=dev-admin@example.com' "${DEFAULT_SHARED_ADMIN_USER}" "${dev_admin_pass}" || printf 'DEFAULT_ADMIN_USERNAME=\nDEFAULT_ADMIN_PASSWORD=\nDEFAULT_ADMIN_EMAIL=' )

MONGO_ROOT_USER=${DEFAULT_SHARED_ADMIN_USER}
MONGO_ROOT_PASSWORD=${mongo_root_pass}
MONGO_APP_USER=template_app
MONGO_APP_PASSWORD=${mongo_app_pass}
SPRING_MONGODB_URI=mongodb://template_app:${mongo_app_pass}@template-mongodb:27017/template?authSource=template
MONGO_MEMORY_LIMIT=1G

JWT_SECRET=${jwt_secret}

PROMETHEUS_BIND_HOST=127.0.0.1
PROMETHEUS_MEMORY_LIMIT=512M
GF_ADMIN_USER=${DEFAULT_SHARED_ADMIN_USER}
GF_ADMIN_PASSWORD=${gf_pass}
GRAFANA_MEMORY_LIMIT=512M
EOF
    chmod 600 "${target_file}"
    log_success "Generated ${target_file} (mode 600) with strong random JWT, MongoDB (root + least-privilege app), and Grafana secrets."
    if docker volume inspect template-mongodb_data >/dev/null 2>&1; then
        if [[ "${profile}" == "dev" ]]; then
            log_warn "Existing Docker volume 'template-mongodb_data' detected. Credentials will be reconciled automatically on '--dev' deploy while preserving data (or run './deploy.sh sync-mongo-auth --dev' / reset with './deploy.sh down mongo --dev -v')."
        else
            log_warn "Existing Docker volume 'template-mongodb_data' detected. If it was initialized with earlier credentials, run './deploy.sh sync-mongo-auth --prod' to preserve data, align credentials in ${target_file}, or reset with './deploy.sh down mongo --prod -v'."
        fi
    fi
}

validate_prod_secrets() {
    local issues=()

    if pod_is_selected "app"; then
        if [[ -z "${JWT_SECRET:-}" || "${JWT_SECRET}" == *"defaultTemplate"* || ${#JWT_SECRET} -lt 32 ]]; then
            issues+=("JWT_SECRET must be explicitly set to a strong Base64 secret (>= 32 chars) in --prod")
        fi
        if [[ "${DEFAULT_ADMIN_ENABLED:-false}" == "true" ]]; then
            issues+=("DEFAULT_ADMIN_ENABLED must be false in --prod")
        fi
        if [[ -z "${SPRING_MONGODB_URI:-}" ]]; then
            issues+=("SPRING_MONGODB_URI is required for 'app' in --prod")
        fi
    fi

    if pod_is_selected "vault" && [[ "${DRY_RUN}" == "true" ]]; then
        log_info "[DRY-RUN] docker compose -f ${COMPOSE_VAULT} up -d"
    fi

    if pod_is_selected "mongo"; then
        if [[ -z "${MONGO_ROOT_PASSWORD:-}" || "${MONGO_ROOT_PASSWORD}" == "admin" || ${#MONGO_ROOT_PASSWORD} -lt 24 ]]; then
            issues+=("MONGO_ROOT_PASSWORD must be set to a strong secret (>= 24 chars) in --prod")
        fi
        if [[ -z "${MONGO_APP_PASSWORD:-}" || "${MONGO_APP_PASSWORD}" == "admin" || ${#MONGO_APP_PASSWORD} -lt 24 ]]; then
            issues+=("MONGO_APP_PASSWORD must be set to a strong secret (>= 24 chars) in --prod")
        fi
    fi

    if pod_is_selected "grafana"; then
        if [[ -z "${GF_ADMIN_PASSWORD:-}" || "${GF_ADMIN_PASSWORD}" == "admin" || ${#GF_ADMIN_PASSWORD} -lt 24 ]]; then
            issues+=("GF_ADMIN_PASSWORD must be set to a strong secret (>= 24 chars) in --prod")
        fi
    fi

    if (( ${#issues[@]} > 0 )); then
        if [[ "${ALLOW_DEFAULT_SECRETS}" == "true" ]]; then
            log_warn "Production secret checks bypassed via --allow-default-secrets:"
            for issue in "${issues[@]}"; do
                log_warn "  - ${issue}"
            done
            return 0
        fi
        log_error "Production security pre-flight failed:"
        for issue in "${issues[@]}"; do
            log_error "  - ${issue}"
        done
        if [[ "${AUTO_YES}" != "true" && "${CI:-false}" != "true" && "${DRY_RUN}" != "true" && -t 0 && -t 1 && ! -f "${SCRIPT_DIR}/.env.prod" ]]; then
            printf '\nGenerate %s with strong cryptographic secrets now? [Y/n]: ' "${SCRIPT_DIR}/.env.prod" >&2
            local answer=""
            read -r answer || answer="n"
            if [[ -z "${answer}" || "${answer}" =~ ^[Yy]$ ]]; then
                cmd_init_env "prod" "false"
                load_env_file_safely "${SCRIPT_DIR}/.env.prod"
                return 0
            fi
        fi
        log_error "Run './deploy.sh init-env --prod' to generate deploy/.env.prod or inject secrets via your secret manager."
        exit 1
    fi
}

# ==============================================================================
# Pod Selection & Compose File Resolution
# ==============================================================================

expand_pod_tokens() {
    local raw_spec="$1"
    local normalized="${raw_spec//,/ }"
    local -a tokens=()
    set -f
    read -ra tokens <<< "${normalized}"
    set +f
    local token
    for token in "${tokens[@]+"${tokens[@]}"}"; do
        token="$(printf '%s' "${token}" | tr '[:upper:]' '[:lower:]')"
        case "${token}" in
            vault|openbao|secrets)
                printf '%s\n' "vault"
                ;;
            mongo|mongodb|db)
                printf '%s\n' "mongo"
                ;;
            app|api|backend|template-service)
                printf '%s\n' "app"
                ;;
            prometheus|prom)
                printf '%s\n' "prometheus"
                ;;
            grafana)
                printf '%s\n' "grafana"
                ;;
            core)
                printf '%s\n' "mongo" "app"
                ;;
            monitoring)
                printf '%s\n' "prometheus" "grafana"
                ;;
            all)
                printf '%s\n' "${CANONICAL_PODS[@]}"
                ;;
            "")
                ;;
            *)
                log_error "Unknown pod/service '${token}'. Available: vault, mongo, app, prometheus, grafana, core, monitoring, all"
                exit 1
                ;;
        esac
    done
}

resolve_selected_pods() {
    if [[ $# -eq 0 ]]; then
        SELECTED_PODS=("${DEFAULT_PODS[@]}")
        return 0
    fi
    local raw_expanded=()
    local spec
    for spec in "$@"; do
        while IFS= read -r pod; do
            [[ -n "${pod}" ]] && raw_expanded+=("${pod}")
        done < <(expand_pod_tokens "${spec}")
    done

    if (( ${#raw_expanded[@]} == 0 )); then
        SELECTED_PODS=("${DEFAULT_PODS[@]}")
        return 0
    fi

    # Deduplicate and preserve deterministic startup order: vault -> mongo -> app -> prometheus -> grafana
    SELECTED_PODS=()
    local canonical
    for canonical in "${CANONICAL_PODS[@]}"; do
        local item
        for item in "${raw_expanded[@]}"; do
            if [[ "${item}" == "${canonical}" ]]; then
                SELECTED_PODS+=("${canonical}")
                break
            fi
        done
    done
}

prompt_pod_selection() {
    printf '\n' >&2
    printf 'Available pods:\n' >&2
    printf '  [1] all        -> vault, mongo, app, prometheus, grafana (full stack from scratch)\n' >&2
    printf '  [2] stack      -> mongo, app, prometheus, grafana\n' >&2
    printf '  [3] app        -> Spring Boot API only\n' >&2
    printf '  [4] core       -> mongo, app\n' >&2
    printf '  [5] monitoring -> prometheus, grafana\n' >&2
    printf '  [6] custom     -> comma-separated list (e.g. vault,mongo,app,prometheus,grafana)\n' >&2
    printf 'Select pods to deploy [1]: ' >&2

    local choice=""
    read -r choice || choice="1"
    case "${choice:-1}" in
        1|all)        printf '%s\n' "all" ;;
        2|stack)      printf '%s\n' "mongo,app,prometheus,grafana" ;;
        3|app)        printf '%s\n' "app" ;;
        4|core)       printf '%s\n' "core" ;;
        5|monitoring) printf '%s\n' "monitoring" ;;
        6|custom)
            printf 'Enter pod list (vault,mongo,app,prometheus,grafana): ' >&2
            local custom_pods=""
            read -r custom_pods || return 1
            printf '%s\n' "${custom_pods}"
            ;;
        *)
            printf '%s\n' "${choice}"
            ;;
    esac
}

pod_is_selected() {
    local target="$1"
    local pod
    for pod in "${SELECTED_PODS[@]+"${SELECTED_PODS[@]}"}"; do
        if [[ "${pod}" == "${target}" ]]; then
            return 0
        fi
    done
    return 1
}

compose_file_for_pod() {
    case "$1" in
        vault)      printf '%s\n' "${COMPOSE_VAULT}" ;;
        mongo)      printf '%s\n' "${COMPOSE_MONGO}" ;;
        app)        printf '%s\n' "${COMPOSE_APP}" ;;
        prometheus) printf '%s\n' "${COMPOSE_PROM}" ;;
        grafana)    printf '%s\n' "${COMPOSE_GRAFANA}" ;;
        *)
            log_error "Internal error: unmapped pod '$1'"
            exit 1
            ;;
    esac
}

compose_args_for_pods() {
    local args=()
    local pod
    for pod in "$@"; do
        args+=("-f" "$(compose_file_for_pod "${pod}")")
        if [[ "${pod}" == "app" && "${SPRING_PROFILES_ACTIVE:-prod}" == "dev" && -f "${COMPOSE_APP_DEV}" ]]; then
            args+=("-f" "${COMPOSE_APP_DEV}")
        fi
    done
    printf '%s\n' "${args[@]}"
}

# ==============================================================================
# Readiness Probes & Rollback Protection
# ==============================================================================

resolve_mongo_image() {
    local img=""
    img="$(docker compose -f "${COMPOSE_MONGO}" config --images 2>/dev/null | head -n 1 || true)"
    if [[ -z "${img}" ]]; then
        img="$(sed -n 's/^[[:space:]]*image:[[:space:]]*//p' "${COMPOSE_MONGO}" | head -n 1 | tr -d "\"'[:space:]")"
    fi
    printf '%s\n' "${img:-mongo:8.2}"
}

mongo_auth_sync_allowed() {
    [[ "${SPRING_PROFILES_ACTIVE:-prod}" == "dev" || "${SYNC_MONGO_AUTH}" == "true" ]]
}

mongo_has_auth_failure() {
    local started_at
    started_at="$(docker inspect --format='{{.State.StartedAt}}' template-mongodb 2>/dev/null || true)"
    if [[ -n "${started_at}" ]]; then
        if docker logs --since "${started_at}" --tail 100 template-mongodb 2>&1 | grep -E 'SCRAM authentication failed|AuthenticationFailed|UserNotFound' >/dev/null; then
            return 0
        fi
    fi
    local health_status health_logs
    health_status="$(docker inspect --format='{{if .State.Health}}{{.State.Health.Status}}{{end}}' template-mongodb 2>/dev/null || true)"
    if [[ "${health_status}" == "unhealthy" ]]; then
        health_logs="$(docker inspect --format='{{if .State.Health}}{{range .State.Health.Log}}{{.Output}}{{end}}{{end}}' template-mongodb 2>/dev/null || true)"
        if printf '%s' "${health_logs}" | grep -F 'Authentication failed' >/dev/null; then
            return 0
        fi
    fi
    return 1
}

sync_mongo_volume_credentials() {
    if [[ "${DRY_RUN}" == "true" ]]; then
        log_info "[DRY-RUN] Would synchronize MongoDB credentials in volume 'template-mongodb_data' to match active configuration (preserving existing data)"
        return 0
    fi

    if ! docker volume inspect template-mongodb_data >/dev/null 2>&1; then
        log_info "Volume 'template-mongodb_data' does not exist yet; first startup will initialize credentials."
        return 0
    fi

    if [[ -z "${MONGO_ROOT_USER:-}" || -z "${MONGO_ROOT_PASSWORD:-}" ]]; then
        log_error "MONGO_ROOT_USER and MONGO_ROOT_PASSWORD must be set to synchronize MongoDB volume credentials."
        return 1
    fi

    local was_running="false"
    if [[ "$(docker inspect --format='{{.State.Running}}' template-mongodb 2>/dev/null || echo 'false')" == "true" ]]; then
        was_running="true"
        log_info "Stopping template-mongodb temporarily to reconcile credentials on existing volume 'template-mongodb_data'..."
        docker stop template-mongodb >/dev/null
    fi

    local mongo_image
    mongo_image="$(resolve_mongo_image)"
    local db_name="${MONGODB_DATABASE:-template}"
    log_info "Reconciling MongoDB credentials in 'template-mongodb_data' using ${mongo_image} (preserving existing data)..."

    if ! docker run --rm --network none \
        -e MONGO_ROOT_USER \
        -e MONGO_ROOT_PASSWORD \
        -e MONGO_APP_USER \
        -e MONGO_APP_PASSWORD \
        -e MONGODB_DATABASE="${db_name}" \
        -v template-mongodb_data:/data/db \
        "${mongo_image}" \
        bash -ec '
            if [[ ! -f /data/db/WiredTiger ]]; then
                echo "Volume /data/db is not initialized yet; skipping credential sync."
                exit 0
            fi
            find /data/db ! -user mongodb -exec chown mongodb:mongodb {} +
            cleanup() {
                gosu mongodb mongod --dbpath /data/db --shutdown >/dev/null 2>&1 || true
            }
            trap cleanup EXIT
            gosu mongodb mongod --dbpath /data/db --bind_ip 127.0.0.1 --noauth --fork --logpath /tmp/mongod-auth-sync.log >/dev/null
            gosu mongodb mongosh --quiet --eval "
                const rootUser = process.env.MONGO_ROOT_USER;
                const rootPwd = process.env.MONGO_ROOT_PASSWORD;
                const appUser = process.env.MONGO_APP_USER;
                const appPwd = process.env.MONGO_APP_PASSWORD;
                const dbName = process.env.MONGODB_DATABASE || \"template\";

                const adminDb = db.getSiblingDB(\"admin\");
                if (adminDb.getUser(rootUser)) {
                    adminDb.updateUser(rootUser, { pwd: rootPwd });
                    print(\"Synchronized MongoDB root user: \" + rootUser);
                } else {
                    adminDb.createUser({ user: rootUser, pwd: rootPwd, roles: [{ role: \"root\", db: \"admin\" }] });
                    print(\"Created MongoDB root user: \" + rootUser);
                }

                if (appUser && appPwd) {
                    const appDb = db.getSiblingDB(dbName);
                    if (appDb.getUser(appUser)) {
                        appDb.updateUser(appUser, { pwd: appPwd });
                        print(\"Synchronized MongoDB app user: \" + appUser + \" (db=\" + dbName + \")\");
                    } else {
                        appDb.createUser({ user: appUser, pwd: appPwd, roles: [{ role: \"readWrite\", db: dbName }] });
                        print(\"Created MongoDB app user: \" + appUser + \" (db=\" + dbName + \")\");
                    }
                }
            "
        '; then
        log_error "Failed to synchronize credentials on volume 'template-mongodb_data'."
        if [[ "${was_running}" == "true" ]]; then
            docker compose -f "${COMPOSE_MONGO}" up -d --force-recreate >/dev/null 2>&1 || true
        fi
        return 1
    fi

    log_success "Synchronized credentials in 'template-mongodb_data' while preserving all existing data."
    return 0
}

run_mongo_exec_expected_env() {
    local eval_script="$1"
    (
        export EXPECTED_MONGO_ROOT_USER="${MONGO_ROOT_USER:-}"
        export EXPECTED_MONGO_ROOT_PASSWORD="${MONGO_ROOT_PASSWORD:-}"
        export EXPECTED_MONGO_APP_USER="${MONGO_APP_USER:-template_app}"
        export EXPECTED_MONGO_APP_PASSWORD="${MONGO_APP_PASSWORD:-}"
        export EXPECTED_MONGO_DB="${MONGODB_DATABASE:-template}"
        docker exec \
            -e EXPECTED_MONGO_ROOT_USER \
            -e EXPECTED_MONGO_ROOT_PASSWORD \
            -e EXPECTED_MONGO_APP_USER \
            -e EXPECTED_MONGO_APP_PASSWORD \
            -e EXPECTED_MONGO_DB \
            template-mongodb mongosh --quiet --eval "${eval_script}" >/dev/null 2>&1
    )
}

ensure_mongo_credentials_aligned() {
    local allow_sync="${1:-true}"
    if [[ "${DRY_RUN}" == "true" ]]; then
        log_info "[DRY-RUN] Would verify template-mongodb root/app credentials match active configuration"
        return 0
    fi

    local check_rc=0
    run_mongo_exec_expected_env '
        const rootUser = process.env.EXPECTED_MONGO_ROOT_USER;
        const rootPwd = process.env.EXPECTED_MONGO_ROOT_PASSWORD;
        const appUser = process.env.EXPECTED_MONGO_APP_USER;
        const appPwd = process.env.EXPECTED_MONGO_APP_PASSWORD;
        const dbName = process.env.EXPECTED_MONGO_DB || "template";

        const containerEnvMatches =
            process.env.MONGO_INITDB_ROOT_USERNAME === rootUser &&
            process.env.MONGO_INITDB_ROOT_PASSWORD === rootPwd &&
            (process.env.MONGO_INITDB_DATABASE || "template") === dbName;

        let rootOk = false;
        try {
            const r = db.getSiblingDB("admin").auth(rootUser, rootPwd);
            rootOk = Boolean(r && r.ok === 1);
        } catch (e) {
            rootOk = false;
        }

        let appOk = true;
        if (appUser && appPwd) {
            try {
                const a = db.getSiblingDB(dbName).auth(appUser, appPwd);
                appOk = Boolean(a && a.ok === 1);
            } catch (e) {
                appOk = false;
            }
        }

        if (rootOk && appOk && containerEnvMatches) {
            quit(0);
        }
        if (rootOk && containerEnvMatches && !appOk) {
            quit(10);
        }
        quit(11);
    ' || check_rc=$?

    if [[ ${check_rc} -eq 0 ]]; then
        return 0
    fi

    if [[ ${check_rc} -ne 10 && ${check_rc} -ne 11 ]]; then
        log_error "Failed to verify MongoDB credential alignment in template-mongodb (exit=${check_rc})."
        return 1
    fi

    if [[ "${allow_sync}" != "true" ]] || ! mongo_auth_sync_allowed; then
        log_error "MongoDB credentials in 'template-mongodb_data' or container environment do not match active configuration."
        log_error "Run './deploy.sh sync-mongo-auth --${SPRING_PROFILES_ACTIVE:-prod}' (or pass '--sync-mongo-auth') to reconcile credentials while preserving existing data."
        return 1
    fi

    if [[ ${check_rc} -eq 10 ]]; then
        log_info "Reconciling MongoDB app user '${MONGO_APP_USER:-template_app}' online on database '${MONGODB_DATABASE:-template}'..."
        run_mongo_exec_expected_env '
            const rootUser = process.env.EXPECTED_MONGO_ROOT_USER;
            const rootPwd = process.env.EXPECTED_MONGO_ROOT_PASSWORD;
            const appUser = process.env.EXPECTED_MONGO_APP_USER;
            const appPwd = process.env.EXPECTED_MONGO_APP_PASSWORD;
            const dbName = process.env.EXPECTED_MONGO_DB || "template";
            db.getSiblingDB("admin").auth(rootUser, rootPwd);
            const appDb = db.getSiblingDB(dbName);
            if (appDb.getUser(appUser)) {
                appDb.updateUser(appUser, { pwd: appPwd });
            } else {
                appDb.createUser({ user: appUser, pwd: appPwd, roles: [{ role: "readWrite", db: dbName }] });
            }
        '
        log_success "MongoDB app user '${MONGO_APP_USER:-template_app}' synchronized online."
        return 0
    fi

    log_warn "MongoDB container/volume credentials differ from active configuration; synchronizing 'template-mongodb_data' and recreating template-mongodb..."
    sync_mongo_volume_credentials
    docker compose -f "${COMPOSE_MONGO}" up -d --force-recreate
    wait_for_mongo_ready "false"
    ensure_mongo_credentials_aligned "false"
}

wait_for_mongo_ready() {
    local allow_auth_sync="${1:-true}"
    if [[ "${DRY_RUN}" == "true" ]]; then
        log_info "[DRY-RUN] Would wait for template-mongodb container healthcheck"
        return 0
    fi
    local max_wait="${HEALTH_TIMEOUT_SECONDS:-90}"
    validate_positive_int "HEALTH_TIMEOUT_SECONDS" "${max_wait}"
    log_info "Waiting for MongoDB pod (template-mongodb) to report healthy (timeout ${max_wait}s)..."
    local deadline=$((SECONDS + max_wait))
    while (( SECONDS < deadline )); do
        local health
        health="$(docker inspect --format='{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' template-mongodb 2>/dev/null || echo 'starting')"
        if [[ "${health}" == "healthy" ]]; then
            log_success "MongoDB pod is healthy."
            return 0
        fi
        if [[ "${health}" == "exited" || "${health}" == "dead" ]]; then
            log_error "MongoDB pod exited prematurely (state=${health})."
            docker compose -f "${COMPOSE_MONGO}" logs --tail 40 || true
            return 1
        fi
        if mongo_has_auth_failure; then
            if [[ "${allow_auth_sync}" == "true" ]] && mongo_auth_sync_allowed; then
                log_warn "Detected authentication mismatch between template-mongodb and existing volume 'template-mongodb_data'."
                sync_mongo_volume_credentials
                docker compose -f "${COMPOSE_MONGO}" up -d --force-recreate
                wait_for_mongo_ready "false"
                return $?
            fi
            log_error "MongoDB authentication failed against existing volume 'template-mongodb_data' (credential mismatch)."
            log_error "Preserve existing data by running: ./deploy.sh sync-mongo-auth --${SPRING_PROFILES_ACTIVE:-prod}"
            log_error "Or reset the volume completely with: ./deploy.sh down mongo --${SPRING_PROFILES_ACTIVE:-prod} -v"
            return 1
        fi
        sleep 1
    done
    log_error "MongoDB pod failed to reach healthy state within ${max_wait}s."
    docker compose -f "${COMPOSE_MONGO}" logs --tail 40 || true
    return 1
}

wait_for_http_ready() {
    local name="$1"
    local url="$2"
    local expect_pattern="$3"
    local max_wait="$4"

    if [[ "${DRY_RUN}" == "true" ]]; then
        log_info "[DRY-RUN] Would probe ${name} readiness at ${url}"
        return 0
    fi

    validate_positive_int "HEALTH_TIMEOUT_SECONDS" "${max_wait}"
    log_info "Waiting for ${name} readiness at ${url} (timeout ${max_wait}s)..."
    local deadline=$((SECONDS + max_wait))
    while (( SECONDS < deadline )); do
        local body
        if body="$(curl -sf --max-time 3 "${url}" 2>/dev/null)"; then
            if [[ -z "${expect_pattern}" ]] || printf '%s' "${body}" | grep -q "${expect_pattern}"; then
                log_success "${name} is ready (${url})."
                return 0
            fi
        fi
        sleep 1
    done
    log_error "${name} failed readiness probe at ${url} within ${max_wait}s."
    return 1
}

# ==============================================================================
# OpenBao (Vault) Secrets & AppRole Integration
# ==============================================================================

is_vault_running() {
    [[ "$(docker inspect --format='{{.State.Running}}' template-openbao 2>/dev/null || echo 'false')" == "true" ]]
}

should_use_vault() {
    if [[ "${VAULT_EXPLICIT_DISABLE}" == "true" ]]; then
        return 1
    fi
    pod_is_selected "vault" || is_vault_running
}

require_vault_prerequisites() {
    if ! command -v python3 >/dev/null 2>&1; then
        log_error "python3 is required for OpenBao secret synchronization."
        exit 1
    fi
}

wait_for_vault_ready() {
    local max_wait="${1:-45}"
    if [[ "${DRY_RUN}" == "true" ]]; then
        log_info "[DRY-RUN] Would wait for OpenBao pod (template-openbao) healthcheck (timeout ${max_wait}s)"
        return 0
    fi

    validate_positive_int "HEALTH_TIMEOUT_SECONDS" "${max_wait}"
    log_info "Waiting for OpenBao pod (template-openbao) to respond (timeout ${max_wait}s)..."
    local deadline=$((SECONDS + max_wait))
    while (( SECONDS < deadline )); do
        local health
        health="$(docker inspect --format='{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' template-openbao 2>/dev/null || echo 'starting')"
        if [[ "${health}" == "healthy" ]]; then
            log_success "OpenBao pod is responding."
            return 0
        fi
        if [[ "${health}" == "exited" || "${health}" == "dead" ]]; then
            log_error "OpenBao pod exited prematurely (state=${health})."
            docker compose -f "${COMPOSE_VAULT}" logs --tail 40 || true
            return 1
        fi
        sleep 1
    done
    log_error "OpenBao pod failed to become ready within ${max_wait}s."
    docker compose -f "${COMPOSE_VAULT}" logs --tail 40 || true
    return 1
}

resolve_vault_keys_file() {
    local profile="${1:-dev}"
    local primary="${SCRIPT_DIR}/.vault.${profile}.keys"
    if [[ -f "${primary}" ]]; then
        printf '%s\n' "${primary}"
        return 0
    fi
    local other_profile="prod"
    [[ "${profile}" == "prod" ]] && other_profile="dev"
    local fallback="${SCRIPT_DIR}/.vault.${other_profile}.keys"
    if [[ -f "${fallback}" ]]; then
        printf '%s\n' "${fallback}"
        return 0
    fi
    printf '%s\n' "${primary}"
}

vault_exec() {
    if [[ -n "${VAULT_ROOT_TOKEN:-}" ]]; then
        BAO_TOKEN="${VAULT_ROOT_TOKEN}" docker exec \
            -e BAO_ADDR=http://127.0.0.1:8200 \
            -e BAO_TOKEN \
            template-openbao "$@"
    else
        docker exec \
            -e BAO_ADDR=http://127.0.0.1:8200 \
            template-openbao "$@"
    fi
}

vault_exec_stdin() {
    if [[ -n "${VAULT_ROOT_TOKEN:-}" ]]; then
        BAO_TOKEN="${VAULT_ROOT_TOKEN}" docker exec -i \
            -e BAO_ADDR=http://127.0.0.1:8200 \
            -e BAO_TOKEN \
            template-openbao "$@"
    else
        docker exec -i \
            -e BAO_ADDR=http://127.0.0.1:8200 \
            template-openbao "$@"
    fi
}

vault_reset_dev_storage() {
    local profile="$1"
    local reason="$2"
    local keys_file="${SCRIPT_DIR}/.vault.${profile}.keys"

    log_warn "${reason}"
    log_warn "[DEV] Reinitializing ONLY OpenBao encrypted storage ('template-openbao_data') with fresh keys; existing data in 'template-mongodb_data', 'template-grafana_data', and 'template-prometheus_data' will be preserved and reconciled with the new credentials."
    docker compose -f "${COMPOSE_VAULT}" down -v
    rm -f "${keys_file}"
    unset VAULT_UNSEAL_KEY_1 VAULT_UNSEAL_KEY_2 VAULT_UNSEAL_KEY_3 VAULT_ROOT_TOKEN VAULT_UI_PASSWORD
    docker compose -f "${COMPOSE_VAULT}" up -d
    wait_for_vault_ready 45
}

vault_init_and_unseal() {
    local profile="${1:-dev}"
    local allow_dev_reset="${2:-true}"
    local status_json
    status_json="$(docker exec -e BAO_ADDR=http://127.0.0.1:8200 template-openbao bao status -format=json 2>/dev/null || true)"

    local init_state sealed_state
    IFS=' ' read -r init_state sealed_state <<< "$(printf '%s' "${status_json}" | python3 -c '
import json, sys
try:
    d = json.load(sys.stdin)
    print("true" if d.get("initialized") else "false", "true" if d.get("sealed", True) else "false")
except Exception:
    print("error error")
')"

    if [[ "${init_state}" == "error" ]]; then
        log_error "Failed to query OpenBao status."
        docker compose -f "${COMPOSE_VAULT}" logs --tail 40 || true
        exit 1
    fi

    local keys_file
    keys_file="$(resolve_vault_keys_file "${profile}")"

    if [[ "${init_state}" == "false" ]]; then
        log_info "Initializing fresh OpenBao Raft storage (3 shares, threshold 2)..."
        local init_json
        init_json="$(docker exec -e BAO_ADDR=http://127.0.0.1:8200 template-openbao bao operator init -key-shares=3 -key-threshold=2 -format=json)"

        local k1 k2 k3 root_tok
        IFS=$'\t' read -r k1 k2 k3 root_tok <<< "$(printf '%s' "${init_json}" | python3 -c '
import json, sys
d = json.load(sys.stdin)
keys = d.get("unseal_keys_b64") or []
print("\t".join([keys[0], keys[1], keys[2], d["root_token"]]))
')"

        local ui_pass
        ui_pass="$(generate_strong_secret 24)"
        keys_file="${SCRIPT_DIR}/.vault.${profile}.keys"

        umask 077
        cat > "${keys_file}" <<EOF
# Auto-generated by deploy.sh OpenBao initialization ($(date '+%Y-%m-%d %H:%M:%S'))
# Protected by .gitignore — never commit!
VAULT_UNSEAL_KEY_1=${k1}
VAULT_UNSEAL_KEY_2=${k2}
VAULT_UNSEAL_KEY_3=${k3}
VAULT_ROOT_TOKEN=${root_tok}
VAULT_UI_USER=${DEFAULT_SHARED_ADMIN_USER}
VAULT_UI_PASSWORD=${ui_pass}
EOF
        chmod 600 "${keys_file}"

        export VAULT_UNSEAL_KEY_1="${k1}"
        export VAULT_UNSEAL_KEY_2="${k2}"
        export VAULT_UNSEAL_KEY_3="${k3}"
        export VAULT_ROOT_TOKEN="${root_tok}"
        export VAULT_UI_USER="${DEFAULT_SHARED_ADMIN_USER}"
        export VAULT_UI_PASSWORD="${ui_pass}"
        log_success "Initialized OpenBao cleanly; unseal keys, root token, and Web UI credentials saved to ${keys_file} (mode 600)."
    else
        if [[ -z "${VAULT_ROOT_TOKEN:-}" ]]; then
            if [[ -f "${keys_file}" ]]; then
                log_info "Loading OpenBao operator keys from ${keys_file}..."
                load_env_file_safely "${keys_file}"
            elif [[ "${profile}" == "dev" && "${allow_dev_reset}" == "true" ]]; then
                vault_reset_dev_storage "${profile}" "OpenBao volume 'template-openbao_data' is already initialized, but ${keys_file} is missing and VAULT_ROOT_TOKEN is unset."
                vault_init_and_unseal "${profile}" "false"
                return 0
            else
                log_error "OpenBao is already initialized, but ${keys_file} was not found and VAULT_ROOT_TOKEN is unset."
                log_error "Provide ${keys_file} or reset OpenBao storage cleanly with './deploy.sh down vault -v'."
                exit 1
            fi
        fi
        export VAULT_UI_USER="${VAULT_UI_USER:-${DEFAULT_SHARED_ADMIN_USER}}"
        if [[ -z "${VAULT_UI_PASSWORD:-}" && -f "${keys_file}" ]]; then
            local generated_ui_pass
            generated_ui_pass="$(generate_strong_secret 24)"
            export VAULT_UI_PASSWORD="${generated_ui_pass}"
            umask 077
            printf 'VAULT_UI_USER=%s\nVAULT_UI_PASSWORD=%s\n' "${VAULT_UI_USER}" "${VAULT_UI_PASSWORD}" >> "${keys_file}"
            chmod 600 "${keys_file}"
        fi
    fi

    if [[ "${sealed_state}" == "true" ]]; then
        if [[ -z "${VAULT_UNSEAL_KEY_1:-}" || -z "${VAULT_UNSEAL_KEY_2:-}" ]]; then
            if [[ "${profile}" == "dev" && "${allow_dev_reset}" == "true" ]]; then
                vault_reset_dev_storage "${profile}" "OpenBao is sealed and VAULT_UNSEAL_KEY_1/VAULT_UNSEAL_KEY_2 are missing."
                vault_init_and_unseal "${profile}" "false"
                return 0
            fi
            log_error "OpenBao is sealed and VAULT_UNSEAL_KEY_1/VAULT_UNSEAL_KEY_2 are missing."
            exit 1
        fi
        log_info "Unsealing OpenBao..."
        if ! (printf '%s\n' "${VAULT_UNSEAL_KEY_1}" | docker exec -i -e BAO_ADDR=http://127.0.0.1:8200 template-openbao sh -c 'read -r k && exec bao operator unseal "$k" >/dev/null' 2>/dev/null && \
              printf '%s\n' "${VAULT_UNSEAL_KEY_2}" | docker exec -i -e BAO_ADDR=http://127.0.0.1:8200 template-openbao sh -c 'read -r k && exec bao operator unseal "$k" >/dev/null' 2>/dev/null); then
            if [[ "${profile}" == "dev" && "${allow_dev_reset}" == "true" ]]; then
                vault_reset_dev_storage "${profile}" "Unseal keys in ${keys_file} do not match existing OpenBao volume 'template-openbao_data'."
                vault_init_and_unseal "${profile}" "false"
                return 0
            fi
            log_error "Failed to unseal OpenBao with provided keys."
            exit 1
        fi
        log_success "OpenBao unsealed."
    fi

    if ! vault_exec bao token lookup >/dev/null 2>&1; then
        if [[ "${profile}" == "dev" && "${allow_dev_reset}" == "true" ]]; then
            vault_reset_dev_storage "${profile}" "VAULT_ROOT_TOKEN from ${keys_file} is rejected by existing OpenBao volume 'template-openbao_data'."
            vault_init_and_unseal "${profile}" "false"
            return 0
        fi
        log_error "VAULT_ROOT_TOKEN is invalid or rejected by OpenBao."
        exit 1
    fi
}

vault_configure_auth_and_policies() {
    if [[ -z "${VAULT_ROOT_TOKEN:-}" ]]; then
        log_error "VAULT_ROOT_TOKEN is required to configure OpenBao policies and AppRole."
        exit 1
    fi

    local secrets_json auth_json
    secrets_json="$(vault_exec bao secrets list -format=json)"
    if ! printf '%s' "${secrets_json}" | python3 -c 'import json,sys; sys.exit(0 if "secret/" in json.load(sys.stdin) else 1)'; then
        log_info "Enabling KV v2 secret engine at 'secret/' in OpenBao..."
        vault_exec bao secrets enable -path=secret -version=2 kv >/dev/null
    fi

    auth_json="$(vault_exec bao auth list -format=json)"
    if ! printf '%s' "${auth_json}" | python3 -c 'import json,sys; sys.exit(0 if "approle/" in json.load(sys.stdin) else 1)'; then
        log_info "Enabling AppRole auth in OpenBao..."
        vault_exec bao auth enable approle >/dev/null
    fi
    if ! printf '%s' "${auth_json}" | python3 -c 'import json,sys; sys.exit(0 if "userpass/" in json.load(sys.stdin) else 1)'; then
        log_info "Enabling Username/Password (Web UI) auth in OpenBao..."
        vault_exec bao auth enable userpass >/dev/null
    fi

    vault_exec_stdin bao policy write template-app-policy - >/dev/null <<'EOF'
path "secret/data/template-service" {
  capabilities = ["read"]
}
path "secret/data/template-service/*" {
  capabilities = ["read"]
}
path "secret/metadata/template-service" {
  capabilities = ["list", "read"]
}
path "secret/metadata/template-service/*" {
  capabilities = ["list", "read"]
}
EOF

    vault_exec bao write auth/approle/role/template-service \
        token_policies="template-app-policy" \
        token_ttl="1h" \
        token_max_ttl="4h" \
        secret_id_ttl="24h" \
        secret_id_num_uses=0 >/dev/null

    vault_exec_stdin bao policy write template-ui-admin - >/dev/null <<'EOF'
path "secret/*" {
  capabilities = ["create", "read", "update", "delete", "list"]
}
path "sys/mounts" {
  capabilities = ["read"]
}
path "sys/mounts/*" {
  capabilities = ["read"]
}
path "sys/health" {
  capabilities = ["read"]
}
path "auth/approle/*" {
  capabilities = ["read", "list"]
}
EOF

    if [[ -n "${VAULT_UI_PASSWORD:-}" ]]; then
        BAO_TOKEN="${VAULT_ROOT_TOKEN}" docker exec \
            -e BAO_ADDR=http://127.0.0.1:8200 \
            -e BAO_TOKEN \
            -e UI_USER="${VAULT_UI_USER:-${DEFAULT_SHARED_ADMIN_USER}}" \
            -e UI_PASS="${VAULT_UI_PASSWORD}" \
            template-openbao sh -c 'exec bao write "auth/userpass/users/${UI_USER}" password="${UI_PASS}" policies="template-ui-admin" >/dev/null'
    fi
}

vault_kv_put_from_env() {
    local kv_path="$1"
    shift
    python3 -c '
import json, os, sys
payload = {k: os.environ.get(k, "") for k in sys.argv[1:]}
print(json.dumps(payload))
' "$@" | vault_exec_stdin bao kv put "secret/${kv_path}" - >/dev/null
}

vault_pull_kv_to_env() {
    local kv_path="$1"
    shift
    local raw_json
    raw_json="$(vault_exec bao kv get -format=json "secret/${kv_path}" 2>/dev/null || true)"
    if [[ -z "${raw_json}" ]]; then
        return 1
    fi

    local kv_lines
    kv_lines="$(printf '%s' "${raw_json}" | python3 -c '
import json, sys
try:
    doc = json.load(sys.stdin)
    data = doc.get("data", {}).get("data")
    if not isinstance(data, dict):
        sys.exit(2)
    for key in sys.argv[1:]:
        if key not in data:
            sys.exit(3)
        val = "" if data[key] is None else str(data[key])
        if "\n" in val or "\r" in val:
            sys.exit(4)
        print(f"{key}={val}")
except SystemExit:
    raise
except Exception:
    sys.exit(1)
' "$@")" || return 1

    local line key val
    while IFS= read -r line; do
        [[ -z "${line}" ]] && continue
        key="${line%%=*}"
        val="${line#*=}"
        if [[ "${key}" =~ ^[A-Z][A-Z0-9_]*$ ]]; then
            printf -v "${key}" '%s' "${val}"
            export "${key}"
        fi
    done <<< "${kv_lines}"
    return 0
}

vault_seed_or_pull_secrets() {
    local profile="${1:-dev}"

    # Clear secret variables that may have come from local .env.* files so OpenBao is single source of truth.
    unset MONGO_ROOT_PASSWORD MONGO_APP_PASSWORD SPRING_MONGODB_URI \
        GF_ADMIN_PASSWORD JWT_SECRET \
        DEFAULT_ADMIN_USERNAME DEFAULT_ADMIN_PASSWORD DEFAULT_ADMIN_EMAIL

    # 1. MongoDB credentials in OpenBao (secret/infra/mongo)
    if vault_pull_kv_to_env "infra/mongo" \
        MONGO_ROOT_USER MONGO_ROOT_PASSWORD MONGO_APP_USER MONGO_APP_PASSWORD MONGODB_DATABASE && \
        [[ -n "${MONGO_ROOT_PASSWORD:-}" && -n "${MONGO_APP_PASSWORD:-}" ]]; then
        log_info "Pulled MongoDB credentials from OpenBao ('secret/infra/mongo')."
    else
        log_info "Seeding OpenBao 'secret/infra/mongo' with fresh random credentials..."
        export MONGO_ROOT_USER="${DEFAULT_SHARED_ADMIN_USER}"
        export MONGO_ROOT_PASSWORD="$(generate_strong_secret 32)"
        export MONGO_APP_USER="template_app"
        export MONGO_APP_PASSWORD="$(generate_strong_secret 32)"
        export MONGODB_DATABASE="${MONGODB_DATABASE:-template}"
        vault_kv_put_from_env "infra/mongo" \
            MONGO_ROOT_USER MONGO_ROOT_PASSWORD MONGO_APP_USER MONGO_APP_PASSWORD MONGODB_DATABASE
        vault_pull_kv_to_env "infra/mongo" \
            MONGO_ROOT_USER MONGO_ROOT_PASSWORD MONGO_APP_USER MONGO_APP_PASSWORD MONGODB_DATABASE
        log_success "Seeded & pulled MongoDB credentials from OpenBao ('secret/infra/mongo')."
    fi

    # 2. Grafana credentials in OpenBao (secret/infra/grafana)
    if vault_pull_kv_to_env "infra/grafana" GF_ADMIN_USER GF_ADMIN_PASSWORD && \
        [[ -n "${GF_ADMIN_PASSWORD:-}" ]]; then
        log_info "Pulled Grafana credentials from OpenBao ('secret/infra/grafana')."
    else
        log_info "Seeding OpenBao 'secret/infra/grafana' with fresh random credentials..."
        export GF_ADMIN_USER="${DEFAULT_SHARED_ADMIN_USER}"
        export GF_ADMIN_PASSWORD="$(generate_strong_secret 32)"
        vault_kv_put_from_env "infra/grafana" GF_ADMIN_USER GF_ADMIN_PASSWORD
        vault_pull_kv_to_env "infra/grafana" GF_ADMIN_USER GF_ADMIN_PASSWORD
        log_success "Seeded & pulled Grafana credentials from OpenBao ('secret/infra/grafana')."
    fi

    # 3. Application profile secrets in OpenBao (secret/template-service/<profile>)
    local app_secret_path="template-service/${profile}"
    if vault_pull_kv_to_env "${app_secret_path}" \
        SPRING_MONGODB_URI JWT_SECRET \
        DEFAULT_ADMIN_ENABLED DEFAULT_ADMIN_USERNAME DEFAULT_ADMIN_PASSWORD DEFAULT_ADMIN_EMAIL && \
        [[ -n "${JWT_SECRET:-}" && -n "${SPRING_MONGODB_URI:-}" ]] && \
        [[ "${profile}" != "dev" || -n "${DEFAULT_ADMIN_PASSWORD:-}" ]]; then
        log_info "Pulled application secrets from OpenBao ('secret/${app_secret_path}')."
    else
        log_info "Seeding OpenBao 'secret/${app_secret_path}' with fresh random credentials..."
        export SPRING_MONGODB_URI="mongodb://${MONGO_APP_USER}:${MONGO_APP_PASSWORD}@template-mongodb:27017/${MONGODB_DATABASE:-template}?authSource=${MONGODB_DATABASE:-template}"
        export JWT_SECRET="$(generate_base64_secret 48)"
        if [[ "${profile}" == "dev" ]]; then
            export DEFAULT_ADMIN_ENABLED="true"
            export DEFAULT_ADMIN_USERNAME="${DEFAULT_SHARED_ADMIN_USER}"
            export DEFAULT_ADMIN_PASSWORD="DevAdm1n$(generate_strong_secret 18)"
            export DEFAULT_ADMIN_EMAIL="dev-admin@example.com"
        else
            export DEFAULT_ADMIN_ENABLED="false"
            export DEFAULT_ADMIN_USERNAME=""
            export DEFAULT_ADMIN_PASSWORD=""
            export DEFAULT_ADMIN_EMAIL=""
        fi
        vault_kv_put_from_env "${app_secret_path}" \
            SPRING_MONGODB_URI JWT_SECRET \
            DEFAULT_ADMIN_ENABLED DEFAULT_ADMIN_USERNAME DEFAULT_ADMIN_PASSWORD DEFAULT_ADMIN_EMAIL
        vault_pull_kv_to_env "${app_secret_path}" \
            SPRING_MONGODB_URI JWT_SECRET \
            DEFAULT_ADMIN_ENABLED DEFAULT_ADMIN_USERNAME DEFAULT_ADMIN_PASSWORD DEFAULT_ADMIN_EMAIL
        log_success "Seeded & pulled application secrets from OpenBao ('secret/${app_secret_path}')."
    fi
}

vault_mint_app_role_creds() {
    local role_id secret_id
    role_id="$(vault_exec bao read -field=role_id auth/approle/role/template-service/role-id)"
    secret_id="$(vault_exec bao write -f -field=secret_id auth/approle/role/template-service/secret-id)"

    export SPRING_CLOUD_VAULT_ENABLED="true"
    export SPRING_CLOUD_VAULT_URI="http://template-openbao:8200"
    export SPRING_CLOUD_VAULT_FAIL_FAST="true"
    export VAULT_ROLE_ID="${role_id}"
    export VAULT_SECRET_ID="${secret_id}"
    log_info "Minted OpenBao AppRole credentials for 'template-service'."
}

prepare_deploy_environment() {
    local profile="${1:-prod}"
    local persist_dev_env="${2:-false}"
    local force_recreate="${3:-false}"

    load_base_env_defaults "${profile}"

    if should_use_vault; then
        USE_VAULT="true"
        if [[ "${profile}" == "prod" ]]; then
            export SPRING_PROFILES_ACTIVE="prod"
            export DEFAULT_ADMIN_ENABLED="false"
            export AUTH_RATE_LIMIT_MAX_REQUESTS="${AUTH_RATE_LIMIT_MAX_REQUESTS:-30}"
        else
            export SPRING_PROFILES_ACTIVE="dev"
            export AUTH_RATE_LIMIT_MAX_REQUESTS="${AUTH_RATE_LIMIT_MAX_REQUESTS:-1000}"
        fi
        export MONGO_ROOT_USER="${MONGO_ROOT_USER:-${DEFAULT_SHARED_ADMIN_USER}}"
        export MONGO_APP_USER="${MONGO_APP_USER:-template_app}"
        export GF_ADMIN_USER="${GF_ADMIN_USER:-${DEFAULT_SHARED_ADMIN_USER}}"

        if [[ "${DRY_RUN}" == "true" ]]; then
            log_info "[DRY-RUN] OpenBao enabled: would deploy/unseal template-openbao, generate random secrets (if absent), pull credentials for mongo/grafana/app, and mint AppRole creds."
            return 0
        fi

        require_vault_prerequisites
        ensure_network

        local vault_flags=("up" "-d")
        if pod_is_selected "vault" && [[ "${force_recreate}" == "true" ]]; then
            vault_flags+=("--force-recreate")
        else
            vault_flags+=("--no-recreate")
        fi
        docker compose -f "${COMPOSE_VAULT}" "${vault_flags[@]}"
        wait_for_vault_ready 45
        vault_init_and_unseal "${profile}"
        vault_configure_auth_and_policies
        vault_seed_or_pull_secrets "${profile}"
        vault_mint_app_role_creds
    else
        USE_VAULT="false"
        export SPRING_CLOUD_VAULT_ENABLED="false"
        export SPRING_CLOUD_VAULT_FAIL_FAST="false"
        unset VAULT_ROLE_ID VAULT_SECRET_ID
        finalize_env_for_profile "${profile}" "${persist_dev_env}"
    fi
}

snapshot_app_rollback_image() {
    ROLLBACK_IMAGE_TAG=""
    if [[ "${DRY_RUN}" == "true" || "${NO_ROLLBACK}" == "true" ]]; then
        return 0
    fi
    local current_img_id
    current_img_id="$(docker inspect --format='{{.Image}}' template-service 2>/dev/null || true)"
    if [[ -n "${current_img_id}" ]]; then
        ROLLBACK_IMAGE_TAG="${APP_IMAGE}:rollback"
        docker tag "${current_img_id}" "${ROLLBACK_IMAGE_TAG}" >/dev/null 2>&1 || ROLLBACK_IMAGE_TAG=""
        if [[ -n "${ROLLBACK_IMAGE_TAG}" ]]; then
            log_info "Tagged running API image for rollback: ${ROLLBACK_IMAGE_TAG}"
        fi
    fi
}

wait_for_container_healthy() {
    local container_name="$1"
    local max_wait="$2"

    if [[ "${DRY_RUN}" == "true" ]]; then
        log_info "[DRY-RUN] Would wait for ${container_name} container healthcheck (timeout ${max_wait}s)"
        return 0
    fi

    validate_positive_int "HEALTH_TIMEOUT_SECONDS" "${max_wait}"
    log_info "Waiting for ${container_name} container healthcheck (timeout ${max_wait}s)..."
    local deadline=$((SECONDS + max_wait))
    while (( SECONDS < deadline )); do
        local health
        health="$(docker inspect --format='{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' "${container_name}" 2>/dev/null || echo 'starting')"
        if [[ "${health}" == "healthy" ]]; then
            log_success "${container_name} is healthy."
            return 0
        fi
        if [[ "${health}" == "exited" || "${health}" == "dead" ]]; then
            log_error "${container_name} exited prematurely (state=${health})."
            return 1
        fi
        sleep 1
    done
    log_error "${container_name} failed to reach healthy state within ${max_wait}s."
    return 1
}

run_app_compose() {
    if [[ "${USE_VAULT}" == "true" ]]; then
        (
            unset SPRING_MONGODB_URI JWT_SECRET \
                DEFAULT_ADMIN_ENABLED DEFAULT_ADMIN_USERNAME DEFAULT_ADMIN_PASSWORD DEFAULT_ADMIN_EMAIL
            docker compose "$@"
        )
    else
        docker compose "$@"
    fi
}

rollback_app_pod() {
    if [[ -z "${ROLLBACK_IMAGE_TAG}" || "${NO_ROLLBACK}" == "true" ]]; then
        return 0
    fi
    log_warn "Attempting automatic rollback of 'app' pod to ${ROLLBACK_IMAGE_TAG}..."
    local app_files=()
    while IFS= read -r line; do
        app_files+=("${line}")
    done < <(compose_args_for_pods "app")
    APP_VERSION="rollback" run_app_compose "${app_files[@]}" up -d --no-build --force-recreate --no-deps || true
    if wait_for_container_healthy "template-service" 45; then
        log_warn "Rollback succeeded; previous API container restored."
    else
        log_error "Automatic rollback failed; manual intervention required."
    fi
}

ensure_grafana_credentials_aligned() {
    if [[ "${DRY_RUN}" == "true" ]]; then
        log_info "[DRY-RUN] Would verify Grafana admin credentials match active configuration"
        return 0
    fi
    if [[ -z "${GF_ADMIN_USER:-}" || -z "${GF_ADMIN_PASSWORD:-}" ]]; then
        return 0
    fi
    if printf 'user = "%s:%s"\n' "${GF_ADMIN_USER}" "${GF_ADMIN_PASSWORD}" | curl -sf --max-time 5 --config - "http://127.0.0.1:3000/api/user" >/dev/null 2>&1; then
        return 0
    fi
    if ! mongo_auth_sync_allowed; then
        log_warn "Grafana admin credentials in existing 'template-grafana_data' differ from active configuration (pass --sync-mongo-auth or update via Grafana CLI)."
        return 0
    fi
    log_warn "Grafana admin password in existing 'template-grafana_data' differs from active credentials; updating password in-place without data loss..."
    if docker exec -e GF_NEW_PASS="${GF_ADMIN_PASSWORD}" grafana sh -c 'grafana cli --homepath /usr/share/grafana admin reset-admin-password "${GF_NEW_PASS}" >/dev/null 2>&1'; then
        log_success "Synchronized Grafana admin credentials in 'template-grafana_data' while preserving all existing dashboards and data."
    else
        log_warn "Could not auto-reset Grafana admin password via CLI; existing Grafana data was left intact."
    fi
}

verify_selected_pods_health() {
    if [[ "${USE_VAULT}" == "true" ]] && [[ "${DRY_RUN}" != "true" ]]; then
        local keys_hint
        keys_hint="$(resolve_vault_keys_file "${SPRING_PROFILES_ACTIVE:-dev}")"
        log_info "OpenBao Web UI : http://${VAULT_BIND_HOST:-127.0.0.1}:${VAULT_PORT:-8200}/ui/ (user: ${VAULT_UI_USER:-${DEFAULT_SHARED_ADMIN_USER}}, keys: ${keys_hint})"
    fi

    if pod_is_selected "app"; then
        if ! wait_for_container_healthy "template-service" "${HEALTH_TIMEOUT_SECONDS}"; then
            docker compose -f "${COMPOSE_APP}" logs --tail 60 || true
            rollback_app_pod
            exit 1
        fi
    fi

    if pod_is_selected "prometheus"; then
        if ! wait_for_http_ready "prometheus" "http://localhost:9090/-/healthy" "" 30; then
            docker compose -f "${COMPOSE_PROM}" logs --tail 30 || true
            exit 1
        fi
    fi

    if pod_is_selected "grafana"; then
        if ! wait_for_http_ready "grafana" "http://localhost:3000/api/health" '"database"' 30; then
            docker compose -f "${COMPOSE_GRAFANA}" logs --tail 30 || true
            exit 1
        fi
        ensure_grafana_credentials_aligned
    fi
}

# ==============================================================================
# Core Pod Lifecycle Operations
# ==============================================================================

deploy_selected_pods() {
    local should_build="${1:-false}"
    local force_recreate="${2:-false}"

    ensure_network

    log_info "Deploying pod(s): [${SELECTED_PODS[*]}] | profile=${SPRING_PROFILES_ACTIVE} | version=${APP_VERSION:-unset}"

    if pod_is_selected "vault" && [[ "${DRY_RUN}" == "true" ]]; then
        log_info "[DRY-RUN] docker compose -f ${COMPOSE_VAULT} up -d"
    fi

    if pod_is_selected "mongo"; then
        if [[ "${SYNC_MONGO_AUTH}" == "true" ]]; then
            sync_mongo_volume_credentials
        fi
        local mongo_flags=("up" "-d")
        [[ "${force_recreate}" == "true" || "${SYNC_MONGO_AUTH}" == "true" ]] && mongo_flags+=("--force-recreate") || mongo_flags+=("--no-recreate")
        if [[ "${DRY_RUN}" == "true" ]]; then
            log_info "[DRY-RUN] docker compose -f ${COMPOSE_MONGO} ${mongo_flags[*]}"
        else
            docker compose -f "${COMPOSE_MONGO}" "${mongo_flags[@]}"
        fi
        wait_for_mongo_ready "true"
        ensure_mongo_credentials_aligned "true"
    fi

    if pod_is_selected "app"; then
        snapshot_app_rollback_image
        local app_files=()
        while IFS= read -r line; do
            app_files+=("${line}")
        done < <(compose_args_for_pods "app")
        local app_flags=("up" "-d" "--no-deps")
        if [[ "${should_build}" == "true" ]]; then
            app_flags+=("--build" "--force-recreate")
        elif [[ "${force_recreate}" == "true" || "${USE_VAULT}" == "true" ]]; then
            app_flags+=("--force-recreate")
        else
            app_flags+=("--no-recreate")
        fi

        if [[ "${DRY_RUN}" == "true" ]]; then
            log_info "[DRY-RUN] APP_VERSION=${APP_VERSION} docker compose ${app_files[*]} ${app_flags[*]} (vault=${USE_VAULT})"
        else
            run_app_compose "${app_files[@]}" "${app_flags[@]}"
            if [[ "${SPRING_PROFILES_ACTIVE}" == "prod" && -n "${APP_VERSION:-}" ]]; then
                docker tag "${APP_IMAGE}:${APP_VERSION}" "${APP_IMAGE}:latest" >/dev/null 2>&1 || true
                log_info "Tagged production image: ${APP_IMAGE}:${APP_VERSION} (+ :latest)"
            fi
        fi
    fi

    local monitoring_pods=()
    pod_is_selected "prometheus" && monitoring_pods+=("prometheus")
    pod_is_selected "grafana" && monitoring_pods+=("grafana")

    if (( ${#monitoring_pods[@]} > 0 )); then
        local mon_files=()
        while IFS= read -r line; do
            mon_files+=("${line}")
        done < <(compose_args_for_pods "${monitoring_pods[@]}")

        local mon_flags=("up" "-d")
        [[ "${force_recreate}" == "true" ]] && mon_flags+=("--force-recreate") || mon_flags+=("--no-recreate")

        if [[ "${DRY_RUN}" == "true" ]]; then
            log_info "[DRY-RUN] docker compose ${mon_files[*]} ${mon_flags[*]}"
        else
            docker compose "${mon_files[@]}" "${mon_flags[@]}"
        fi
    fi

    verify_selected_pods_health
    log_success "Deployed pod(s) [${SELECTED_PODS[*]}] successfully."
    cmd_status
}

cmd_down() {
    local volumes_flag="${1:-}"
    require_docker_prerequisites

    local compose_files=()
    while IFS= read -r line; do
        compose_files+=("${line}")
    done < <(compose_args_for_pods "${SELECTED_PODS[@]}")

    log_info "Stopping pod(s): [${SELECTED_PODS[*]}] ${volumes_flag}..."
    if [[ "${DRY_RUN}" == "true" ]]; then
        log_info "[DRY-RUN] docker compose ${compose_files[*]} down ${volumes_flag}"
        return 0
    fi

    if [[ -n "${volumes_flag}" ]]; then
        docker compose "${compose_files[@]}" down "${volumes_flag}"
    else
        docker compose "${compose_files[@]}" down
    fi

    if (( ${#SELECTED_PODS[@]} == ${#CANONICAL_PODS[@]} )); then
        docker network rm "${NETWORK_EDGE}" "${NETWORK_DB}" "${NETWORK_MONITORING}" "${NETWORK_VAULT}" >/dev/null 2>&1 || true
    fi
    if [[ "${volumes_flag}" == "-v" ]] && pod_is_selected "vault"; then
        rm -f "${SCRIPT_DIR}/.vault.dev.keys" "${SCRIPT_DIR}/.vault.prod.keys"
        log_info "Removed OpenBao unseal/key files (deploy/.vault.*.keys)."
    fi
    log_success "Stopped pod(s): [${SELECTED_PODS[*]}]."
}

cmd_status() {
    if [[ "${DRY_RUN}" == "true" ]]; then
        return 0
    fi
    printf '\n'
    log_info "=== Template Service Pod Status (version=$(version_read_gradle "${BUILD_GRADLE}" 2>/dev/null || echo 'unknown')) ==="
    docker compose \
        -f "${COMPOSE_VAULT}" \
        -f "${COMPOSE_MONGO}" \
        -f "${COMPOSE_APP}" \
        -f "${COMPOSE_PROM}" \
        -f "${COMPOSE_GRAFANA}" \
        ps
    printf '\n'
}

cmd_logs() {
    require_docker_prerequisites
    local compose_files=()
    while IFS= read -r line; do
        compose_files+=("${line}")
    done < <(compose_args_for_pods "${SELECTED_PODS[@]}")
    docker compose "${compose_files[@]}" logs -f --tail 100
}

cmd_version_info() {
    local current
    current="$(version_read_gradle "${BUILD_GRADLE}")"
    printf 'Current build.gradle version : %s\n' "${current}"
    printf '  --dev  (default, no bump)  : %s\n' "$(version_compute "${current}" dev none)"
    printf '  --dev  --patch             : %s\n' "$(version_compute "${current}" dev patch)"
    printf '  --dev  --minor             : %s\n' "$(version_compute "${current}" dev minor)"
    printf '  --dev  --major             : %s\n' "$(version_compute "${current}" dev major)"
    printf '  --prod (graduate snapshot) : %s\n' "$(version_compute "${current}" prod none)"
    printf '  --prod --patch             : %s\n' "$(version_compute "${current}" prod patch)"
    printf '  --prod --minor             : %s\n' "$(version_compute "${current}" prod minor)"
    printf '  --prod --major             : %s\n' "$(version_compute "${current}" prod major)"
}

# ==============================================================================
# Verification Gate (Dev Profile Only — Skipped in Prod)
# ==============================================================================

run_dev_verification_suite() {
    if [[ "${SKIP_TESTS}" == "true" ]]; then
        log_warn "[DEV] Skipping verification suite (--skip-tests)."
        return 0
    fi

    if [[ "${DRY_RUN}" == "true" ]]; then
        log_info "[DRY-RUN] [DEV] Would execute: ./gradlew spotlessCheck test jacocoTestReport jacocoTestCoverageVerification"
        if pod_is_selected "app"; then
            log_info "[DRY-RUN] [DEV] Would execute: ./regression.sh deploy --base-url http://localhost:${APP_PORT}"
        fi
        return 0
    fi

    resolve_java_home
    ensure_gradlew

    log_info "[DEV] [1/2] Running Spotless, JUnit + Testcontainers tests, and 95% JaCoCo gate..."
    (
        cd "${PROJECT_ROOT}"
        unset SPRING_PROFILES_ACTIVE SPRING_MONGODB_URI SPRING_MONGODB_DATABASE \
            MANAGEMENT_SERVER_PORT JWT_SECRET \
            AUTH_RATE_LIMIT_MAX_REQUESTS APP_SECURITY_CORS_ALLOWED_ORIGINS \
            DEFAULT_ADMIN_ENABLED DEFAULT_ADMIN_USERNAME DEFAULT_ADMIN_PASSWORD DEFAULT_ADMIN_EMAIL \
            DEFAULT_ADMIN_SYNC_PASSWORD \
            SPRING_CLOUD_VAULT_ENABLED SPRING_CLOUD_VAULT_URI SPRING_CLOUD_VAULT_FAIL_FAST \
            VAULT_ROLE_ID VAULT_SECRET_ID
        ./gradlew spotlessCheck test jacocoTestReport jacocoTestCoverageVerification --no-daemon
    )
    log_success "[DEV] [1/2] Spotless, JUnit, and JaCoCo 95% gate passed."

    if pod_is_selected "app"; then
        local mgmt_url="http://localhost:${MANAGEMENT_SERVER_PORT:-8082}"
        log_info "[DEV] [2/2] Running Bruno API regression suite against http://localhost:${APP_PORT} (management: ${mgmt_url})..."
        (cd "${PROJECT_ROOT}" && BRUNO_ADMIN_USER="${DEFAULT_ADMIN_USERNAME:-}" BRUNO_ADMIN_PASSWORD="${DEFAULT_ADMIN_PASSWORD:-}" ./regression.sh deploy --base-url "http://localhost:${APP_PORT}" --management-url "${mgmt_url}")
        log_success "[DEV] [2/2] Bruno API regression suite passed."
    else
        log_info "[DEV] [2/2] Skipping Bruno API regression suite ('app' pod was not deployed)."
    fi
}

# ==============================================================================
# High-Level Deployment Flow (--dev / --prod)
# ==============================================================================

execute_profile_deploy() {
    local profile="$1"       # dev | prod
    local bump_type="$2"     # none | patch | minor | major | custom
    local custom_ver="$3"
    local should_build="$4"

    require_docker_prerequisites

    if [[ "${profile}" == "prod" && "${ALLOW_DIRTY}" != "true" && "${DRY_RUN}" != "true" ]]; then
        if [[ -n "$(git -C "${PROJECT_ROOT}" status --porcelain 2>/dev/null || true)" ]]; then
            log_error "Refusing --prod deployment from a dirty git working tree. Commit/stash changes or pass --allow-dirty."
            exit 1
        fi
    fi

    if [[ "${INTERACTIVE_POD_SELECT}" == "true" && -t 0 && -t 1 ]]; then
        local picked
        picked="$(prompt_pod_selection)"
        resolve_selected_pods "${picked}"
    fi

    local current_version target_version
    current_version="$(version_read_gradle "${BUILD_GRADLE}")"

    if [[ "${profile}" == "dev" ]]; then
        if [[ "${bump_type}" == "none" && "${AUTO_YES}" != "true" && "${CI:-false}" != "true" && -t 0 && -t 1 ]]; then
            target_version="$(version_prompt_dev_selection "${current_version}")"
        else
            target_version="$(version_compute "${current_version}" dev "${bump_type}" "${custom_ver}")"
        fi
    else
        target_version="$(version_compute "${current_version}" prod "${bump_type}" "${custom_ver}")"
    fi

    local profile_upper
    profile_upper="$(printf '%s' "${profile}" | tr '[:lower:]' '[:upper:]')"

    log_info "============================================================"
    log_info "Deployment Plan"
    log_info "  Profile        : ${profile_upper}"
    log_info "  Version        : ${current_version} -> ${target_version}"
    log_info "  Selected Pods  : ${SELECTED_PODS[*]}"
    log_info "  Secrets Mode   : $(should_use_vault && echo "OpenBao (UI: http://127.0.0.1:${VAULT_PORT:-8200}/ui/)" || echo "env (.env.${profile} / shell)")"
    log_info "  Tests Policy   : $( [[ "${profile}" == "prod" ]] && echo 'SKIPPED (prod)' || echo 'FULL (Spotless + JUnit/JaCoCo + Bruno)' )"
    log_info "  Dry-Run        : ${DRY_RUN}"
    log_info "============================================================"

    export APP_VERSION="${target_version}"
    prepare_deploy_environment "${profile}" "true" "false"

    if [[ "${target_version}" != "${current_version}" ]]; then
        version_write_gradle "${BUILD_GRADLE}" "${target_version}" "${DRY_RUN}"
    else
        log_info "Keeping build.gradle version at '${target_version}'."
    fi

    deploy_selected_pods "${should_build}" "false"

    if [[ "${profile}" == "dev" ]]; then
        run_dev_verification_suite
        log_success "[DEV] Deployment (${target_version}) and full verification completed!"
    else
        log_success "[PROD] Deployment (${target_version}) completed for pod(s) [${SELECTED_PODS[*]}]. Tests skipped by prod policy."
        if [[ "${NEXT_SNAPSHOT}" == "true" ]]; then
            local next_snap
            next_snap="$(version_next_dev_snapshot "${target_version}")"
            version_write_gradle "${BUILD_GRADLE}" "${next_snap}" "${DRY_RUN}"
            log_info "[PROD] Prepared build.gradle for next dev cycle: ${next_snap}"
        fi
    fi
}

# ==============================================================================
# Help & CLI Argument Parsing
# ==============================================================================

show_help() {
    printf "${COLOR_BLUE}Template Service — Production-Grade Deployment & Version CLI${COLOR_RESET}\n\n"
    cat <<EOF
Usage:
  ./deploy.sh --prod [pods/options] [--patch | --minor | --major | --set-version X.Y.Z]
  ./deploy.sh --dev  [pods/options] [--patch | --minor | --major | --set-version X.Y.Z-SNAPSHOT]
  ./deploy.sh <command> [pods] [options]

Profiles:
  --prod                    Production deploy: converts SNAPSHOT -> release SemVer, builds
                            versioned image, deploys selected pod(s), verifies readiness,
                            auto-rolls back failed app deploys, and SKIPS all tests.
  --dev                     Development deploy: keeps SNAPSHOT version without bumping
                            (or interactively offers bump options in TTY), deploys pods,
                            and runs ALL tests (Spotless + JUnit/JaCoCo 95% + Bruno).

Version Flags:
  --patch                   Bump PATCH version (prod: X.Y.(Z+1), dev: X.Y.(Z+1)-SNAPSHOT)
  --minor                   Bump MINOR version (prod: X.(Y+1).0, dev: X.(Y+1).0-SNAPSHOT)
  --major                   Bump MAJOR version (prod: (X+1).0.0, dev: (X+1).0.0-SNAPSHOT)
  --set-version <ver>       Set explicit SemVer (rejects -SNAPSHOT in --prod)
  --next-snapshot           After --prod deploy succeeds, advance build.gradle to next -SNAPSHOT

Pod Selection (spin up one, selected, or all pods at once):
  --vault, --openbao                 Include OpenBao secrets server + Web UI (generates/pulls creds)
  --no-vault                         Disable OpenBao integration even if template-openbao is running
  --mongo, --mongodb                 Include MongoDB container
  --app, --api                       Include template-service Spring Boot container
  --prometheus, --prom               Include Prometheus container
  --grafana                          Include Grafana container
  --pod, --pods, --services <list>   Comma-separated or repeatable pod names:
                                     vault, mongo, app, prometheus, grafana, core, monitoring, all
  --all                              Deploy ALL containers from scratch (vault, mongo, app, prometheus, grafana)
  --select                           Interactive pod picker menu (TTY)

Operational Flags:
  --build / --no-build      Force or skip Docker image build (default: build in --dev/--prod)
  --dry-run                 Print resolved plan without modifying build.gradle or Docker
  -y, --yes, --no-prompt    Non-interactive mode (keeps current SNAPSHOT in --dev)
  --allow-default-secrets   Allow dev default credentials during local --prod simulation
  --allow-dirty             Allow --prod deploy when git working tree is dirty
  --sync-mongo-auth         Reconcile existing template-mongodb_data user credentials with active env (preserves data)
  --no-rollback             Disable automatic app container rollback on failed health check
  --skip-tests              Skip test execution in --dev (never runs in --prod anyway)
  --timeout <seconds>       Readiness probe timeout (default: 90)

Commands:
  init-env [--prod|--dev]       Generate deploy/.env.<profile> (chmod 600) with strong random secrets
  sync-mongo-auth --dev|--prod  Sync existing template-mongodb_data credentials to .env.<profile> & restart mongo (preserves data)
  up [pods] [--build]           Start selected pod(s)
  down [pods] [-v]              Stop and remove selected pod(s) (-v removes volumes)
  restart [pods] [--build]      Recreate selected pod(s)
  status | ps                   Show container health, ports, and active version
  logs [pods]                   Follow logs for selected pod(s)
  version                       Show current build.gradle version and SemVer bump previews
  help | -h | --help            Show this help message

Examples:
  ./deploy.sh --dev --all                        # Setup ALL containers (OpenBao + Mongo + App + Prom + Grafana)
  ./deploy.sh --dev --vault                      # Deploy OpenBao (Web UI enabled) & generate/seed creds
  ./deploy.sh --dev --vault --mongo --app        # Deploy OpenBao + Mongo + App using Vault-managed secrets
  ./deploy.sh --dev                              # Dev SNAPSHOT build (uses OpenBao if running, else .env.dev)
  ./deploy.sh --dev --yes --pods core            # Non-interactive dev deploy of mongo+app + tests
  ./deploy.sh --dev --patch                      # Bump dev SNAPSHOT patch in build.gradle + test
  ./deploy.sh sync-mongo-auth --dev              # Reconcile existing mongo volume creds (keep data)
  ./deploy.sh --prod --all                       # Production full setup with OpenBao & random secrets
  ./deploy.sh --prod --patch --app               # Patch release + rolling deploy ONLY app pod
  ./deploy.sh --prod --minor --mongo --app       # Minor release + deploy mongo & app pods
  ./deploy.sh --prod --major --all --next-snapshot # Major release all pods + prepare next SNAPSHOT
  ./deploy.sh --prod --patch --dry-run           # Preview release version & pod plan safely
  ./deploy.sh version                            # Inspect current version & bump candidates
EOF
}

set_bump_once() {
    local current_bump="$1"
    local new_bump="$2"
    if [[ "${current_bump}" != "none" ]]; then
        log_error "Conflicting version flags: cannot combine '--${current_bump}' with '--${new_bump}'."
        exit 1
    fi
    printf '%s\n' "${new_bump}"
}

main() {
    if [[ $# -eq 0 ]]; then
        show_help
        return 0
    fi

    local command="deploy"
    local profile=""
    local bump_type="none"
    local custom_version=""
    local should_build=""
    local volumes_flag=""
    local force_flag="false"
    local pod_specs=()

    case "$1" in
        init-env|up|down|restart|sync-mongo-auth|status|ps|logs|version|help|--help|-h)
            command="$1"
            shift
            ;;
    esac

    while [[ $# -gt 0 ]]; do
        case "$1" in
            --prod)
                profile="prod"
                ;;
            --dev)
                profile="dev"
                ;;
            --major)
                bump_type="$(set_bump_once "${bump_type}" "major")"
                ;;
            --minor)
                bump_type="$(set_bump_once "${bump_type}" "minor")"
                ;;
            --patch)
                bump_type="$(set_bump_once "${bump_type}" "patch")"
                ;;
            --set-version)
                if [[ $# -lt 2 ]]; then
                    log_error "Missing value for --set-version"
                    exit 1
                fi
                bump_type="$(set_bump_once "${bump_type}" "custom")"
                custom_version="$2"
                shift
                ;;
            --set-version=*)
                bump_type="$(set_bump_once "${bump_type}" "custom")"
                custom_version="${1#*=}"
                ;;
            --next-snapshot)
                NEXT_SNAPSHOT=true
                ;;
            --pod|--pods|--service|--services)
                if [[ $# -lt 2 ]]; then
                    log_error "Missing value for $1"
                    exit 1
                fi
                pod_specs+=("$2")
                shift
                ;;
            --pod=*|--pods=*|--service=*|--services=*)
                pod_specs+=("${1#*=}")
                ;;
            --vault|--openbao)
                VAULT_EXPLICIT_DISABLE=false
                pod_specs+=("vault")
                ;;
            --no-vault)
                VAULT_EXPLICIT_DISABLE=true
                ;;
            --mongo|--mongodb)
                pod_specs+=("mongo")
                ;;
            --app|--api)
                pod_specs+=("app")
                ;;
            --prometheus|--prom)
                pod_specs+=("prometheus")
                ;;
            --grafana)
                pod_specs+=("grafana")
                ;;
            --all)
                VAULT_EXPLICIT_DISABLE=false
                pod_specs=("all")
                ;;
            --select)
                INTERACTIVE_POD_SELECT=true
                ;;
            --build)
                should_build="true"
                ;;
            --no-build)
                should_build="false"
                ;;
            --dry-run)
                DRY_RUN=true
                ;;
            -y|--yes|--no-prompt)
                AUTO_YES=true
                ;;
            --allow-default-secrets)
                ALLOW_DEFAULT_SECRETS=true
                ;;
            --allow-dirty)
                ALLOW_DIRTY=true
                ;;
            --sync-mongo-auth)
                SYNC_MONGO_AUTH=true
                ;;
            --no-rollback)
                NO_ROLLBACK=true
                ;;
            --skip-tests|--no-tests)
                SKIP_TESTS=true
                ;;
            --timeout)
                if [[ $# -lt 2 ]]; then
                    log_error "Missing value for --timeout"
                    exit 1
                fi
                validate_positive_int "--timeout" "$2"
                HEALTH_TIMEOUT_SECONDS="$2"
                shift
                ;;
            --timeout=*)
                validate_positive_int "--timeout" "${1#*=}"
                HEALTH_TIMEOUT_SECONDS="${1#*=}"
                ;;
            -v|--volumes)
                volumes_flag="-v"
                ;;
            -f|--force)
                force_flag="true"
                ;;
            -h|--help)
                show_help
                return 0
                ;;
            -*)
                log_error "Unknown option: '$1'"
                show_help
                exit 1
                ;;
            *)
                pod_specs+=("$1")
                ;;
        esac
        shift
    done

    case "${command}" in
        help|--help|-h)
            show_help
            return 0
            ;;
        init-env)
            cmd_init_env "${profile:-prod}" "${force_flag}"
            return 0
            ;;
        version)
            cmd_version_info
            return 0
            ;;
        status|ps)
            load_base_env_defaults "${profile:-dev}"
            cmd_status
            return 0
            ;;
        logs)
            if (( ${#pod_specs[@]} == 0 )) && is_vault_running; then
                pod_specs=("all")
            fi
            resolve_selected_pods "${pod_specs[@]+"${pod_specs[@]}"}"
            load_base_env_defaults "${profile:-dev}"
            cmd_logs
            return 0
            ;;
        down)
            if (( ${#pod_specs[@]} == 0 )) && (is_vault_running || docker container inspect template-openbao >/dev/null 2>&1 || ([[ -n "${volumes_flag}" ]] && docker volume inspect template-openbao_data >/dev/null 2>&1)); then
                pod_specs=("all")
            fi
            resolve_selected_pods "${pod_specs[@]+"${pod_specs[@]}"}"
            load_base_env_defaults "${profile:-dev}"
            cmd_down "${volumes_flag}"
            return 0
            ;;
        restart)
            if [[ -z "${profile}" ]]; then
                log_error "Explicit profile (--dev or --prod) is required for 'restart' to prevent accidental prod-to-dev downgrades."
                exit 1
            fi
            resolve_selected_pods "${pod_specs[@]+"${pod_specs[@]}"}"
            export APP_VERSION="$(version_read_gradle "${BUILD_GRADLE}")"
            prepare_deploy_environment "${profile}" "true" "true"
            deploy_selected_pods "${should_build:-false}" "true"
            return 0
            ;;
        sync-mongo-auth)
            if [[ -z "${profile}" ]]; then
                log_error "Explicit profile (--dev or --prod) is required for 'sync-mongo-auth' to prevent accidental insecure dev defaults."
                exit 1
            fi
            require_docker_prerequisites
            SELECTED_PODS=("mongo")
            prepare_deploy_environment "${profile}" "true" "false"
            ensure_network
            SYNC_MONGO_AUTH=true
            sync_mongo_volume_credentials
            if [[ "${DRY_RUN}" == "true" ]]; then
                log_info "[DRY-RUN] docker compose -f ${COMPOSE_MONGO} up -d --force-recreate"
            else
                docker compose -f "${COMPOSE_MONGO}" up -d --force-recreate
            fi
            wait_for_mongo_ready "false"
            ensure_mongo_credentials_aligned "false"
            log_success "MongoDB volume credentials and container are aligned (${profile})."
            return 0
            ;;
        up)
            if [[ -z "${profile}" ]]; then
                log_error "Explicit profile (--dev or --prod) is required for 'up' to prevent accidental insecure dev defaults."
                exit 1
            fi
            resolve_selected_pods "${pod_specs[@]+"${pod_specs[@]}"}"
            execute_profile_deploy "${profile}" "${bump_type}" "${custom_version}" "${should_build:-true}"
            return 0
            ;;
        deploy)
            if [[ -z "${profile}" ]]; then
                log_error "Specify a deployment profile (--dev or --prod) or a command (up, down, restart, status, logs, version)."
                show_help
                exit 1
            fi
            resolve_selected_pods "${pod_specs[@]+"${pod_specs[@]}"}"
            execute_profile_deploy "${profile}" "${bump_type}" "${custom_version}" "${should_build:-true}"
            return 0
            ;;
    esac
}

main "$@"
