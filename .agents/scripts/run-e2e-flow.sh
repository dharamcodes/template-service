#!/usr/bin/env bash
# End-of-flow verification runner: quick gates -> format -> all tests -> >=95% coverage
# -> Bruno CI -> local full-stack deploy -> Bruno deploy -> clean teardown.
# Redirects verbose output to .agents/cache/ and prints a compact <= 25-line summary.

set -euo pipefail

REPO_ROOT="$(git rev-parse --show-toplevel 2>/dev/null || pwd)"
CACHE_DIR="${REPO_ROOT}/.agents/cache"
LAST_VERIFIED_FILE="${CACHE_DIR}/last-verified.env"
GATES_ENV="${REPO_ROOT}/.agents/project-gates.env"
DESIGN_DIR=""
DIFF_BASE="HEAD"
SKIP_COVERAGE=false
SKIP_BRUNO=false
SKIP_DEPLOY=false
KEEP_ALIVE=false
FORCE_RUN=false
DEPLOYED=false
FAILS=0

usage() {
    cat <<'EOF'
Usage: run-e2e-flow.sh [--force] [--design-dir DIR] [--base REF] [--skip-coverage] [--skip-bruno] [--skip-deploy] [--keep-alive]
  --force            Bypass .agents/cache/last-verified.env tree-hash step cache and run cold checks
  --design-dir DIR   Validate design doc gate_status & Mermaid safety in DIR
  --base REF         Git ref for diff-lint (default: HEAD)
  --skip-coverage    Skip coverage verification (when deselected by Borr at G0)
  --skip-bruno       Skip Bruno CI & Bruno deploy suites (when deselected by Borr at G0)
  --skip-deploy      Run quick, format, tests, coverage & Bruno CI only (skip Docker deploy)
  --keep-alive       Keep deployed stack running after Bruno deploy verification
EOF
}

while [[ $# -gt 0 ]]; do
    case "$1" in
        --force) FORCE_RUN=true; shift ;;
        --design-dir)
            [[ $# -ge 2 ]] || { echo "ERROR: --design-dir requires DIR" >&2; exit 2; }
            DESIGN_DIR="${2:-}"; shift 2 ;;
        --base)
            [[ $# -ge 2 ]] || { echo "ERROR: --base requires REF" >&2; exit 2; }
            DIFF_BASE="${2:-HEAD}"; shift 2 ;;
        --skip-coverage) SKIP_COVERAGE=true; shift ;;
        --skip-bruno) SKIP_BRUNO=true; shift ;;
        --skip-deploy) SKIP_DEPLOY=true; shift ;;
        --keep-alive) KEEP_ALIVE=true; shift ;;
        -h|--help) usage; exit 0 ;;
        *) echo "ERROR: unknown argument: $1" >&2; usage >&2; exit 2 ;;
    esac
done

cd "${REPO_ROOT}"
mkdir -p "${CACHE_DIR}"

if [[ -f "${GATES_ENV}" ]]; then
    # shellcheck disable=SC1090
    source "${GATES_ENV}"
fi

# Auto-detect JAVA_HOME for non-interactive shells (e.g., SDKMAN lazy-loaded in ~/.zshrc)
if [[ -z "${JAVA_HOME:-}" && -x "${HOME}/.sdkman/candidates/java/current/bin/java" ]]; then
    export JAVA_HOME="${HOME}/.sdkman/candidates/java/current"
    export PATH="${JAVA_HOME}/bin:${PATH}"
fi

FMT_CMD="${GATE_FORMAT_CMD:-./gradlew spotlessCheck --console=plain --quiet}"
TEST_CMD="${GATE_TEST_CMD:-./gradlew test --console=plain --quiet}"
COV_CMD="${GATE_COVERAGE_CMD:-./gradlew jacocoTestCoverageVerification --console=plain --quiet}"
BRUNO_CI_CMD="${GATE_BRUNO_CMD:-}"
DEPLOY_CMD="${GATE_DEPLOY_CMD:-}"
BRUNO_DEPLOY_CMD="${GATE_BRUNO_DEPLOY_CMD:-}"
TEARDOWN_CMD="${GATE_TEARDOWN_CMD:-}"

[[ -z "${BRUNO_CI_CMD}" && -f "regression.sh" ]] && BRUNO_CI_CMD="./regression.sh ci"
[[ -z "${DEPLOY_CMD}" && -f "deploy/deploy.sh" ]] && DEPLOY_CMD="./deploy/deploy.sh --dev --yes --skip-tests --all"
[[ -z "${BRUNO_DEPLOY_CMD}" && -f "regression.sh" ]] && BRUNO_DEPLOY_CMD="./regression.sh deploy"
[[ -z "${TEARDOWN_CMD}" && -f "deploy/deploy.sh" ]] && TEARDOWN_CMD="./deploy/deploy.sh down all --dev -v"

compute_worktree_hash() {
    python3 - "${REPO_ROOT}" "${CACHE_DIR}" <<'PY'
import hashlib, os, subprocess, sys
repo_root, cache_dir = sys.argv[1], os.path.realpath(sys.argv[2])
def git_bytes(*args):
    r = subprocess.run(["git", "-c", "color.ui=false", *args], cwd=repo_root, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
    return r.stdout if r.returncode == 0 else b""
head = git_bytes("rev-parse", "HEAD").strip() or b"no-git"
diff = git_bytes("diff", "--no-ext-diff", "--binary", "HEAD") if head != b"no-git" else b""
h = hashlib.sha256(b"HEAD:" + head + b"\0DIFF:" + diff + b"\0UNTRACKED:")
for raw in sorted(p for p in git_bytes("ls-files", "--others", "--exclude-standard", "-z").split(b"\0") if p):
    rel = raw.decode("utf-8", "surrogateescape")
    full = os.path.join(repo_root, rel)
    real = os.path.realpath(full)
    if rel == ".agents/cache" or rel.startswith(".agents/cache/") or real == cache_dir or real.startswith(cache_dir + os.sep):
        continue
    data = os.readlink(full).encode("utf-8", "surrogateescape") if os.path.islink(full) else (open(full, "rb").read() if os.path.isfile(full) else b"")
    h.update(raw + b"\0" + str(len(data)).encode("ascii") + b"\0" + data)
print(h.hexdigest())
PY
}

read_cached_hash() {
    local key="${1:-}" line val=""
    [[ -f "${LAST_VERIFIED_FILE}" && -n "${key}" ]] || return 0
    while IFS= read -r line || [[ -n "${line}" ]]; do
        case "${line}" in
            "${key}="*) val="${line#*=}"; val="${val%$'\r'}" ;;
        esac
    done < "${LAST_VERIFIED_FILE}"
    printf '%s' "${val}"
}

write_cached_hash() {
    local target_key="${1:-}" target_hash="${2:-}"
    local fmt_h test_h cov_h bruno_h tmp_file="${LAST_VERIFIED_FILE}.tmp.$$"
    mkdir -p "${CACHE_DIR}"
    fmt_h="$(read_cached_hash "FORMAT_HASH")"
    test_h="$(read_cached_hash "TEST_HASH")"
    cov_h="$(read_cached_hash "COVERAGE_HASH")"
    bruno_h="$(read_cached_hash "BRUNO_CI_HASH")"
    case "${target_key}" in
        FORMAT_HASH) fmt_h="${target_hash}" ;;
        TEST_HASH) test_h="${target_hash}" ;;
        COVERAGE_HASH) cov_h="${target_hash}" ;;
        BRUNO_CI_HASH) bruno_h="${target_hash}" ;;
        *) return 0 ;;
    esac
    {
        if [[ -n "${fmt_h}" ]]; then printf 'FORMAT_HASH=%s\n' "${fmt_h}"; fi
        if [[ -n "${test_h}" ]]; then printf 'TEST_HASH=%s\n' "${test_h}"; fi
        if [[ -n "${cov_h}" ]]; then printf 'COVERAGE_HASH=%s\n' "${cov_h}"; fi
        if [[ -n "${bruno_h}" ]]; then printf 'BRUNO_CI_HASH=%s\n' "${bruno_h}"; fi
        printf 'UPDATED_AT=%s\n' "$(date -u +"%Y-%m-%dT%H:%M:%SZ")"
    } > "${tmp_file}"
    mv -f "${tmp_file}" "${LAST_VERIFIED_FILE}"
}

cleanup() {
    if [[ "${DEPLOYED}" == "true" && "${KEEP_ALIVE}" == "false" && -n "${TEARDOWN_CMD}" ]]; then
        if eval "${TEARDOWN_CMD}" >"${CACHE_DIR}/e2e-teardown.log" 2>&1; then
            printf '[PASS] %-14s | stack torn down cleanly\n' "Teardown"
        else
            printf '[WARN] %-14s | see %s\n' "Teardown" "${CACHE_DIR}/e2e-teardown.log"
        fi
    fi
}
trap cleanup EXIT

run_step() {
    local label="$1" cmd="$2" cache_key="${3:-}" log_file="${CACHE_DIR}/e2e-${1}.log"
    if [[ -z "${cmd}" ]]; then
        printf '[SKIP] %-14s | not configured\n' "${label}"
        return 0
    fi
    if [[ "${FORCE_RUN}" == "false" && -n "${cache_key}" && "$(read_cached_hash "${cache_key}")" == "${WORKTREE_HASH}" ]]; then
        printf '[PASS] %-14s | cached (unchanged tree %s)\n' "${label}" "${WORKTREE_HASH:0:8}"
        return 0
    fi
    if eval "${cmd}" >"${log_file}" 2>&1; then
        local tail_info
        tail_info="$(tail -n 1 "${log_file}" 2>/dev/null | tr -d '\r' | cut -c1-90 || true)"
        if [[ -n "${cache_key}" ]]; then
            WORKTREE_HASH="$(compute_worktree_hash)"
            write_cached_hash "${cache_key}" "${WORKTREE_HASH}"
        fi
        printf '[PASS] %-14s | %s\n' "${label}" "${tail_info:-ok}"
        return 0
    fi
    printf '[FAIL] %-14s | see %s (last 5 lines)\n' "${label}" "${log_file}"
    tail -n 5 "${log_file}" 2>/dev/null || true
    FAILS=$((FAILS + 1))
    return 1
}

WORKTREE_HASH="$(compute_worktree_hash)"
PROJECT_NAME="${GATE_PROJECT_NAME:-$(basename "${REPO_ROOT}")}"
echo "=== run-e2e-flow (${PROJECT_NAME} @ $(git rev-parse --short HEAD 2>/dev/null || echo 'no-git')) ==="

QUICK_ARGS=(--quick --base "${DIFF_BASE}")
[[ -n "${DESIGN_DIR}" ]] && QUICK_ARGS+=(--design-dir "${DESIGN_DIR}")
run_step "QuickGates" ".agents/scripts/verify-gates.sh ${QUICK_ARGS[*]}" || true
run_step "Format" "${FMT_CMD}" "FORMAT_HASH" || true
run_step "Tests" "${TEST_CMD}" "TEST_HASH" || true
if [[ "${SKIP_COVERAGE}" == "true" ]]; then
    printf '[SKIP] %-14s | --skip-coverage set\n' "Coverage"
else
    run_step "Coverage" "${COV_CMD}" "COVERAGE_HASH" || true
fi
if [[ "${SKIP_BRUNO}" == "true" ]]; then
    printf '[SKIP] %-14s | --skip-bruno set\n' "BrunoCI"
else
    run_step "BrunoCI" "${BRUNO_CI_CMD}" "BRUNO_CI_HASH" || true
fi

if [[ "${SKIP_DEPLOY}" == "true" ]]; then
    printf '[SKIP] %-14s | --skip-deploy set\n' "DeployStack"
    printf '[SKIP] %-14s | --skip-deploy set\n' "BrunoDeploy"
elif [[ "${FAILS}" -gt 0 ]]; then
    printf '[SKIP] %-14s | skipped due to prior gate failure(s)\n' "DeployStack"
    printf '[SKIP] %-14s | skipped due to prior gate failure(s)\n' "BrunoDeploy"
elif ! command -v docker >/dev/null 2>&1 || ! docker info >/dev/null 2>&1; then
    printf '[FAIL] %-14s | Docker daemon unavailable\n' "DeployStack"
    FAILS=$((FAILS + 1))
else
    # Clear any stale local dev stack/volumes before fresh end-of-flow deploy
    [[ -n "${TEARDOWN_CMD}" ]] && eval "${TEARDOWN_CMD}" >"${CACHE_DIR}/e2e-preclean.log" 2>&1 || true
    DEPLOYED=true
    if run_step "DeployStack" "${DEPLOY_CMD}"; then
        if [[ "${SKIP_BRUNO}" == "true" ]]; then
            printf '[SKIP] %-14s | --skip-bruno set\n' "BrunoDeploy"
        else
            run_step "BrunoDeploy" "${BRUNO_DEPLOY_CMD}" || true
        fi
    fi
fi

if [[ "${FAILS}" -gt 0 ]]; then
    echo "RESULT: FAIL (${FAILS} end-of-flow failure(s))"
    exit 1
fi
echo "RESULT: PASS"
