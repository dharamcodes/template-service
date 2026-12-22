#!/usr/bin/env bash
set -Eeuo pipefail

# ==============================================================================
# OTT Serial Episode Scheduling Workflow — Colored CLI E2E Verification Script
# ==============================================================================
# Exercises:
#   - JWT auth signup/login (primary + secondary BOLA user)
#   - CRUD lifecycle: CREATED -> WAITING -> SCHEDULED
#   - Real-time Java 27 virtual-thread observer: SCHEDULED -> PLAYING -> COMPLETED
#   - Negative guards: 401, 403 BOLA, 400 partial schedule, 409 duplicate & 409 E0041
#   - Per-step latency telemetry & colored summary statistics table (min/avg/max/p95)
#   - Guaranteed cleanup via EXIT trap
# ==============================================================================

BASE_URL="${BASE_URL:-http://localhost:8081}"
MANAGEMENT_URL="${MANAGEMENT_URL:-}"
SCHEDULE_DELAY_SECONDS="${SCHEDULE_DELAY_SECONDS:-2}"
EPISODE_DURATION_SECONDS="${EPISODE_DURATION_SECONDS:-2}"
POLL_TIMEOUT_SECONDS="${POLL_TIMEOUT_SECONDS:-15}"

if [[ -n "${NO_COLOR:-}" || ! -t 1 ]]; then
  C_RESET="" C_BOLD="" C_DIM="" C_RED="" C_GREEN="" C_YELLOW="" C_BLUE="" C_MAGENTA="" C_CYAN=""
else
  C_RESET=$'\033[0m'
  C_BOLD=$'\033[1m'
  C_DIM=$'\033[2m'
  C_RED=$'\033[31m'
  C_GREEN=$'\033[32m'
  C_YELLOW=$'\033[33m'
  C_BLUE=$'\033[34m'
  C_MAGENTA=$'\033[35m'
  C_CYAN=$'\033[36m'
fi

TMP_DIR="$(mktemp -d)"
RUN_ID="$(date +%s)_$$"
PRIMARY_USER="e2e_pri_${RUN_ID}"
SECONDARY_USER="e2e_sec_${RUN_ID}"
USER_PASS="E2eWorkflowPass123!"
EPISODE_ID="e2e-ep-${RUN_ID}"
SERIES_ID="e2e-ser-${RUN_ID}"

PRIMARY_TOKEN=""
SECONDARY_TOKEN=""
EPISODE_CREATED=0
EPISODE_DELETED=0

TOTAL_STEPS=0
PASSED_STEPS=0
FAILED_STEPS=0
LATENCIES_MS=()

now_ms() {
  python3 -c 'import time; print(int(time.time() * 1000))'
}

iso_utc_plus() {
  local offset_secs="$1"
  python3 -c 'import datetime, sys; print((datetime.datetime.now(datetime.timezone.utc) + datetime.timedelta(seconds=int(sys.argv[1]))).strftime("%Y-%m-%dT%H:%M:%SZ"))' "${offset_secs}"
}

json_get() {
  local file="$1" expr="$2"
  python3 - "$file" "$expr" <<'PY'
import json, sys
path, expr = sys.argv[1], sys.argv[2]
try:
    data = json.load(open(path, encoding="utf-8"))
except Exception:
    print("")
    sys.exit(0)
cur = data
for part in expr.split("."):
    if part == "length":
        cur = len(cur) if isinstance(cur, (list, dict, str)) else 0
    elif isinstance(cur, list) and part.isdigit():
        cur = cur[int(part)] if int(part) < len(cur) else ""
    elif isinstance(cur, dict):
        cur = cur.get(part, "")
    else:
        cur = ""
        break
print("" if cur is None else cur)
PY
}

cleanup() {
  if [[ "${EPISODE_CREATED}" -eq 1 && "${EPISODE_DELETED}" -eq 0 && -n "${PRIMARY_TOKEN}" ]]; then
    curl -sS -o /dev/null -X DELETE \
      -H "Authorization: Bearer ${PRIMARY_TOKEN}" \
      "${BASE_URL}/api/v1/episodes/${EPISODE_ID}" || true
  fi
  rm -rf "${TMP_DIR}"
}
trap cleanup EXIT

HTTP_STATUS=""
HTTP_BODY_FILE="${TMP_DIR}/body.json"
HTTP_LATENCY_MS=0

http_call() {
  local method="$1" path="$2" token="${3:-}" body="${4:-}"
  local start end
  start="$(now_ms)"
  local curl_args=(-sS -o "${HTTP_BODY_FILE}" -w "%{http_code}" -X "${method}")
  if [[ -n "${token}" ]]; then
    curl_args+=(-H "Authorization: Bearer ${token}")
  fi
  if [[ -n "${body}" ]]; then
    curl_args+=(-H "Content-Type: application/json" -d "${body}")
  fi
  HTTP_STATUS="$(curl "${curl_args[@]}" "${BASE_URL}${path}" || echo "000")"
  end="$(now_ms)"
  HTTP_LATENCY_MS=$((end - start))
}

record_step() {
  local label="$1" passed="$2" latency="$3" detail="$4"
  TOTAL_STEPS=$((TOTAL_STEPS + 1))
  LATENCIES_MS+=("${latency}")
  if [[ "${passed}" == "1" ]]; then
    PASSED_STEPS=$((PASSED_STEPS + 1))
    printf "  ${C_GREEN}[PASS]${C_RESET} %-48s ${C_DIM}(%4dms)${C_RESET}  ${C_CYAN}%s${C_RESET}\n" "${label}" "${latency}" "${detail}"
  else
    FAILED_STEPS=$((FAILED_STEPS + 1))
    printf "  ${C_RED}[FAIL]${C_RESET} %-48s ${C_DIM}(%4dms)${C_RESET}  ${C_RED}%s${C_RESET}\n" "${label}" "${latency}" "${detail}"
  fi
}

poll_until_state() {
  local target_state="$1" timeout_secs="$2"
  local start_ms now_val deadline_ms observed=""
  start_ms="$(now_ms)"
  deadline_ms=$((start_ms + timeout_secs * 1000))
  while true; do
    http_call GET "/api/v1/episodes/${EPISODE_ID}/state" "${PRIMARY_TOKEN}"
    if [[ "${HTTP_STATUS}" == "200" ]]; then
      observed="$(json_get "${HTTP_BODY_FILE}" "state")"
      if [[ "${observed}" == "${target_state}" ]]; then
        now_val="$(now_ms)"
        record_step "Observer auto-transition -> ${target_state}" 1 $((now_val - start_ms)) "state=${observed}"
        return 0
      fi
    fi
    now_val="$(now_ms)"
    if [[ "${now_val}" -ge "${deadline_ms}" ]]; then
      record_step "Observer auto-transition -> ${target_state}" 0 $((now_val - start_ms)) "timeout; last_state=${observed:-http_${HTTP_STATUS}}"
      return 1
    fi
    sleep 0.25
  done
}

print_banner() {
  printf "\n${C_BOLD}${C_MAGENTA}==============================================================================${C_RESET}\n"
  printf "${C_BOLD}${C_CYAN}  OTT Serial Episode Scheduling Workflow — E2E Verification Suite${C_RESET}\n"
  printf "${C_DIM}  Target: %s | Run ID: %s | Schedule: +%ss / Duration: %ss${C_RESET}\n" \
    "${BASE_URL}" "${RUN_ID}" "${SCHEDULE_DELAY_SECONDS}" "${EPISODE_DURATION_SECONDS}"
  printf "${C_BOLD}${C_MAGENTA}==============================================================================${C_RESET}\n\n"
}

print_stats() {
  local suite_elapsed_ms="$1"
  local stats_line
  stats_line="$(python3 - ${LATENCIES_MS[@]+"${LATENCIES_MS[@]}"} <<'PY'
import math, sys
vals = sorted(int(x) for x in sys.argv[1:]) if len(sys.argv) > 1 else [0]
mn = vals[0]
mx = vals[-1]
avg = sum(vals) / len(vals)
idx = max(0, min(len(vals) - 1, math.ceil(0.95 * len(vals)) - 1))
p95 = vals[idx]
print(f"{mn} {avg:.1f} {mx} {p95}")
PY
)"
  local min_ms avg_ms max_ms p95_ms
  read -r min_ms avg_ms max_ms p95_ms <<<"${stats_line}"

  local pass_rate="0.0"
  if [[ "${TOTAL_STEPS}" -gt 0 ]]; then
    pass_rate="$(python3 -c "print(f'{(${PASSED_STEPS} / ${TOTAL_STEPS}) * 100:.1f}')")"
  fi

  printf "\n${C_BOLD}${C_BLUE}------------------------------------------------------------------------------${C_RESET}\n"
  printf "${C_BOLD}  E2E Execution Summary & Latency Statistics${C_RESET}\n"
  printf "${C_BOLD}${C_BLUE}------------------------------------------------------------------------------${C_RESET}\n"
  printf "  Total Steps : ${C_BOLD}%-6d${C_RESET}  Passed : ${C_GREEN}%-6d${C_RESET}  Failed : ${C_RED}%-6d${C_RESET}  Pass Rate : ${C_BOLD}%s%%${C_RESET}\n" \
    "${TOTAL_STEPS}" "${PASSED_STEPS}" "${FAILED_STEPS}" "${pass_rate}"
  printf "  Latency (ms): min=${C_CYAN}%s${C_RESET}  avg=${C_CYAN}%s${C_RESET}  p95=${C_YELLOW}%s${C_RESET}  max=${C_YELLOW}%s${C_RESET}  total=${C_BOLD}%sms${C_RESET}\n" \
    "${min_ms}" "${avg_ms}" "${p95_ms}" "${max_ms}" "${suite_elapsed_ms}"
  printf "${C_BOLD}${C_BLUE}------------------------------------------------------------------------------${C_RESET}\n\n"
}

SUITE_START_MS="$(now_ms)"
print_banner

# 1. Health check (supports same-port bootRun and split management port 8082 in Docker deploy)
HEALTH_URL="${MANAGEMENT_URL:-${BASE_URL}}/actuator/health"
HEALTH_START_MS="$(now_ms)"
HTTP_STATUS="$(curl -sS -o "${HTTP_BODY_FILE}" -w "%{http_code}" "${HEALTH_URL}" || echo "000")"
if [[ -z "${MANAGEMENT_URL}" && "${HTTP_STATUS}" != "200" && "${BASE_URL}" == *":8081" ]]; then
  HEALTH_URL="${BASE_URL%:8081}:8082/actuator/health"
  HTTP_STATUS="$(curl -sS -o "${HTTP_BODY_FILE}" -w "%{http_code}" "${HEALTH_URL}" || echo "000")"
fi
HTTP_LATENCY_MS=$(($(now_ms) - HEALTH_START_MS))
if [[ "${HTTP_STATUS}" == "200" ]]; then
  record_step "1. Actuator health check" 1 "${HTTP_LATENCY_MS}" "HTTP 200 UP (${HEALTH_URL})"
else
  record_step "1. Actuator health check" 0 "${HTTP_LATENCY_MS}" "HTTP ${HTTP_STATUS} (${HEALTH_URL} unreachable)"
  print_stats $(($(now_ms) - SUITE_START_MS))
  exit 1
fi

# 2. Signup & login primary + secondary users
http_call POST "/api/v1/auth/signup" "" "{\"userName\":\"${PRIMARY_USER}\",\"email\":\"${PRIMARY_USER}@example.com\",\"password\":\"${USER_PASS}\",\"role\":\"APP_USER\",\"isActive\":true}"
if [[ "${HTTP_STATUS}" == "200" ]]; then
  record_step "2a. Signup primary APP_USER" 1 "${HTTP_LATENCY_MS}" "user=${PRIMARY_USER}"
else
  record_step "2a. Signup primary APP_USER" 0 "${HTTP_LATENCY_MS}" "HTTP ${HTTP_STATUS}"
fi

http_call POST "/api/v1/auth/login" "" "{\"userName\":\"${PRIMARY_USER}\",\"password\":\"${USER_PASS}\"}"
PRIMARY_TOKEN="$(json_get "${HTTP_BODY_FILE}" "token")"
if [[ "${HTTP_STATUS}" == "200" && -n "${PRIMARY_TOKEN}" ]]; then
  record_step "2b. Login primary APP_USER" 1 "${HTTP_LATENCY_MS}" "JWT acquired"
else
  record_step "2b. Login primary APP_USER" 0 "${HTTP_LATENCY_MS}" "HTTP ${HTTP_STATUS}"
fi

http_call POST "/api/v1/auth/signup" "" "{\"userName\":\"${SECONDARY_USER}\",\"email\":\"${SECONDARY_USER}@example.com\",\"password\":\"${USER_PASS}\",\"role\":\"APP_USER\",\"isActive\":true}"
http_call POST "/api/v1/auth/login" "" "{\"userName\":\"${SECONDARY_USER}\",\"password\":\"${USER_PASS}\"}"
SECONDARY_TOKEN="$(json_get "${HTTP_BODY_FILE}" "token")"
if [[ "${HTTP_STATUS}" == "200" && -n "${SECONDARY_TOKEN}" ]]; then
  record_step "2c. Signup & login secondary BOLA user" 1 "${HTTP_LATENCY_MS}" "user=${SECONDARY_USER}"
else
  record_step "2c. Signup & login secondary BOLA user" 0 "${HTTP_LATENCY_MS}" "HTTP ${HTTP_STATUS}"
fi

# 3. Unauthenticated guard
http_call GET "/api/v1/episodes/${EPISODE_ID}"
if [[ "${HTTP_STATUS}" == "401" ]]; then
  record_step "3. Reject unauthenticated GET (401)" 1 "${HTTP_LATENCY_MS}" "HTTP 401"
else
  record_step "3. Reject unauthenticated GET (401)" 0 "${HTTP_LATENCY_MS}" "got HTTP ${HTTP_STATUS}"
fi

# 4. Create episode -> CREATED
http_call POST "/api/v1/episodes" "${PRIMARY_TOKEN}" "{\"episodeId\":\"${EPISODE_ID}\",\"seriesId\":\"${SERIES_ID}\",\"title\":\"E2E Pilot Episode\",\"seasonNumber\":1,\"episodeNumber\":1}"
STATE="$(json_get "${HTTP_BODY_FILE}" "state")"
if [[ "${HTTP_STATUS}" == "201" && "${STATE}" == "CREATED" ]]; then
  EPISODE_CREATED=1
  record_step "4. POST /api/v1/episodes -> CREATED (201)" 1 "${HTTP_LATENCY_MS}" "episodeId=${EPISODE_ID} state=${STATE}"
else
  record_step "4. POST /api/v1/episodes -> CREATED (201)" 0 "${HTTP_LATENCY_MS}" "HTTP ${HTTP_STATUS} state=${STATE}"
fi

# 5. Duplicate episodeId -> 409 E0006
http_call POST "/api/v1/episodes" "${PRIMARY_TOKEN}" "{\"episodeId\":\"${EPISODE_ID}\",\"seriesId\":\"${SERIES_ID}\",\"title\":\"Duplicate\",\"seasonNumber\":1,\"episodeNumber\":1}"
ERR_CODE="$(json_get "${HTTP_BODY_FILE}" "errorCode")"
if [[ "${HTTP_STATUS}" == "409" && "${ERR_CODE}" == "E0006" ]]; then
  record_step "5. Reject duplicate episodeId (409 E0006)" 1 "${HTTP_LATENCY_MS}" "errorCode=${ERR_CODE}"
else
  record_step "5. Reject duplicate episodeId (409 E0006)" 0 "${HTTP_LATENCY_MS}" "HTTP ${HTTP_STATUS} errorCode=${ERR_CODE}"
fi

# 6. PUT metadata -> WAITING
http_call PUT "/api/v1/episodes/${EPISODE_ID}" "${PRIMARY_TOKEN}" "{\"title\":\"E2E Pilot Episode (Ready)\"}"
STATE="$(json_get "${HTTP_BODY_FILE}" "state")"
if [[ "${HTTP_STATUS}" == "200" && "${STATE}" == "WAITING" ]]; then
  record_step "6. PUT metadata -> WAITING (200)" 1 "${HTTP_LATENCY_MS}" "state=${STATE}"
else
  record_step "6. PUT metadata -> WAITING (200)" 0 "${HTTP_LATENCY_MS}" "HTTP ${HTTP_STATUS} state=${STATE}"
fi

# 7. Reject partial schedule -> 400 E0039
PARTIAL_TIME="$(iso_utc_plus 60)"
http_call PUT "/api/v1/episodes/${EPISODE_ID}" "${PRIMARY_TOKEN}" "{\"scheduledAt\":\"${PARTIAL_TIME}\"}"
ERR_CODE="$(json_get "${HTTP_BODY_FILE}" "errorCode")"
if [[ "${HTTP_STATUS}" == "400" && "${ERR_CODE}" == "E0039" ]]; then
  record_step "7. Reject partial schedule (400 E0039)" 1 "${HTTP_LATENCY_MS}" "errorCode=${ERR_CODE}"
else
  record_step "7. Reject partial schedule (400 E0039)" 0 "${HTTP_LATENCY_MS}" "HTTP ${HTTP_STATUS} errorCode=${ERR_CODE}"
fi

# 8. PUT schedule -> SCHEDULED (starts in SCHEDULE_DELAY_SECONDS, runs EPISODE_DURATION_SECONDS)
SCHED_TIME="$(iso_utc_plus "${SCHEDULE_DELAY_SECONDS}")"
http_call PUT "/api/v1/episodes/${EPISODE_ID}" "${PRIMARY_TOKEN}" "{\"scheduledAt\":\"${SCHED_TIME}\",\"durationSeconds\":${EPISODE_DURATION_SECONDS}}"
STATE="$(json_get "${HTTP_BODY_FILE}" "state")"
if [[ "${HTTP_STATUS}" == "200" && "${STATE}" == "SCHEDULED" ]]; then
  record_step "8. PUT schedule -> SCHEDULED (200)" 1 "${HTTP_LATENCY_MS}" "scheduledAt=${SCHED_TIME} dur=${EPISODE_DURATION_SECONDS}s"
else
  record_step "8. PUT schedule -> SCHEDULED (200)" 0 "${HTTP_LATENCY_MS}" "HTTP ${HTTP_STATUS} state=${STATE}"
fi

# 9. Cross-user BOLA check -> 403 E0005
http_call GET "/api/v1/episodes/${EPISODE_ID}" "${SECONDARY_TOKEN}"
ERR_CODE="$(json_get "${HTTP_BODY_FILE}" "errorCode")"
if [[ "${HTTP_STATUS}" == "403" && "${ERR_CODE}" == "E0005" ]]; then
  record_step "9. Reject cross-user BOLA GET (403 E0005)" 1 "${HTTP_LATENCY_MS}" "errorCode=${ERR_CODE}"
else
  record_step "9. Reject cross-user BOLA GET (403 E0005)" 0 "${HTTP_LATENCY_MS}" "HTTP ${HTTP_STATUS} errorCode=${ERR_CODE}"
fi

# 10. Filtered list query
http_call GET "/api/v1/episodes?seriesId=${SERIES_ID}&page=0&size=20" "${PRIMARY_TOKEN}"
TOTAL_ELEMS="$(json_get "${HTTP_BODY_FILE}" "totalElements")"
if [[ "${HTTP_STATUS}" == "200" && "${TOTAL_ELEMS}" == "1" ]]; then
  record_step "10. GET filtered episode list (200)" 1 "${HTTP_LATENCY_MS}" "totalElements=${TOTAL_ELEMS}"
else
  record_step "10. GET filtered episode list (200)" 0 "${HTTP_LATENCY_MS}" "HTTP ${HTTP_STATUS} totalElements=${TOTAL_ELEMS}"
fi

# 11. Real-time virtual-thread observer: SCHEDULED -> PLAYING
poll_until_state "PLAYING" "${POLL_TIMEOUT_SECONDS}" || true

# 12. Reject PUT while PLAYING -> 409 E0041
http_call PUT "/api/v1/episodes/${EPISODE_ID}" "${PRIMARY_TOKEN}" "{\"title\":\"Mutate While Playing\"}"
ERR_CODE="$(json_get "${HTTP_BODY_FILE}" "errorCode")"
if [[ "${HTTP_STATUS}" == "409" && "${ERR_CODE}" == "E0041" ]]; then
  record_step "12. Reject PUT in PLAYING (409 E0041)" 1 "${HTTP_LATENCY_MS}" "errorCode=${ERR_CODE}"
else
  record_step "12. Reject PUT in PLAYING (409 E0041)" 0 "${HTTP_LATENCY_MS}" "HTTP ${HTTP_STATUS} errorCode=${ERR_CODE}"
fi

# 13. Real-time virtual-thread observer: PLAYING -> COMPLETED
poll_until_state "COMPLETED" "${POLL_TIMEOUT_SECONDS}" || true

# 14. Reject PUT while COMPLETED -> 409 E0041
http_call PUT "/api/v1/episodes/${EPISODE_ID}" "${PRIMARY_TOKEN}" "{\"title\":\"Mutate While Completed\"}"
ERR_CODE="$(json_get "${HTTP_BODY_FILE}" "errorCode")"
if [[ "${HTTP_STATUS}" == "409" && "${ERR_CODE}" == "E0041" ]]; then
  record_step "14. Reject PUT in COMPLETED (409 E0041)" 1 "${HTTP_LATENCY_MS}" "errorCode=${ERR_CODE}"
else
  record_step "14. Reject PUT in COMPLETED (409 E0041)" 0 "${HTTP_LATENCY_MS}" "HTTP ${HTTP_STATUS} errorCode=${ERR_CODE}"
fi

# 15. Verify full 5-state audit history
http_call GET "/api/v1/episodes/${EPISODE_ID}" "${PRIMARY_TOKEN}"
HIST_LEN="$(json_get "${HTTP_BODY_FILE}" "transitionHistory.length")"
STATE="$(json_get "${HTTP_BODY_FILE}" "state")"
if [[ "${HTTP_STATUS}" == "200" && "${STATE}" == "COMPLETED" && "${HIST_LEN}" == "5" ]]; then
  record_step "15. Verify 5-state transitionHistory audit trail" 1 "${HTTP_LATENCY_MS}" "state=${STATE} history=${HIST_LEN}"
else
  record_step "15. Verify 5-state transitionHistory audit trail" 0 "${HTTP_LATENCY_MS}" "HTTP ${HTTP_STATUS} state=${STATE} history=${HIST_LEN}"
fi

# 16. Delete episode -> 204
http_call DELETE "/api/v1/episodes/${EPISODE_ID}" "${PRIMARY_TOKEN}"
if [[ "${HTTP_STATUS}" == "204" ]]; then
  EPISODE_DELETED=1
  record_step "16. DELETE /api/v1/episodes/{id} (204)" 1 "${HTTP_LATENCY_MS}" "cleaned up"
else
  record_step "16. DELETE /api/v1/episodes/{id} (204)" 0 "${HTTP_LATENCY_MS}" "HTTP ${HTTP_STATUS}"
fi

print_stats $(($(now_ms) - SUITE_START_MS))

if [[ "${FAILED_STEPS}" -gt 0 ]]; then
  exit 1
fi
exit 0
