#!/usr/bin/env bash
#
# Generates a consolidated workflow summary with:
# 1. Brief description summary of the change request
# 2. Status of the workflow run (Quality, Tests, Coverage)
# 3. Direct clickable URLs to changes (PR diffs, commits, logs)
# 4. Updates PR body with ONE single CI status indicator (🟢 Passing or 🔴 Failing)
#

set -Eeuo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=.github/scripts/ci/common.sh
source "${SCRIPT_DIR}/common.sh"

cd "${PROJECT_ROOT}"

log_info "=== Generating CI Workflow Run & Change Summary ==="

SUMMARY_FILE="${PROJECT_ROOT}/build/workflow-summary.md"
mkdir -p "${PROJECT_ROOT}/build"

# Resolve environment variables with sane defaults
EVENT_NAME="${EVENT_NAME:-${GITHUB_EVENT_NAME:-local}}"
PIPELINE_RESULT="${PIPELINE_RESULT:-unknown}"
QUALITY_RESULT="${QUALITY_RESULT:-unknown}"
TEST_RESULT="${TEST_RESULT:-unknown}"
REPOSITORY="${REPOSITORY:-${GITHUB_REPOSITORY:-dharamcodes/template-service}}"
SERVER_URL="${SERVER_URL:-${GITHUB_SERVER_URL:-https://github.com}}"
RUN_ID="${RUN_ID:-${GITHUB_RUN_ID:-}}"
RUN_ATTEMPT="${RUN_ATTEMPT:-${GITHUB_RUN_ATTEMPT:-1}}"
COMMIT_SHA="${COMMIT_SHA:-${GITHUB_SHA:-$(git rev-parse HEAD 2>/dev/null || echo 'HEAD')}}"
COMMIT_SHA_SHORT="${COMMIT_SHA:0:7}"
REF_NAME="${REF_NAME:-${GITHUB_REF_NAME:-$(git branch --show-current 2>/dev/null || echo 'unknown')}}"

# PR-specific fields
PR_NUMBER="${PR_NUMBER:-}"
PR_TITLE="${PR_TITLE:-}"
PR_URL="${PR_URL:-}"
PR_AUTHOR="${PR_AUTHOR:-}"
PR_BASE="${PR_BASE:-}"
PR_HEAD="${PR_HEAD:-}"
PR_BODY="${PR_BODY:-}"

# Commit-specific fields (for push events)
HEAD_COMMIT_MESSAGE="${HEAD_COMMIT_MESSAGE:-$(git log -1 --pretty=%B 2>/dev/null || echo 'No commit message')}"
HEAD_COMMIT_AUTHOR="${HEAD_COMMIT_AUTHOR:-$(git log -1 --pretty=%an 2>/dev/null || echo 'Unknown')}"

# Determine Overall Status
if [[ "${PIPELINE_RESULT}" == "success" || ("${QUALITY_RESULT}" == "success" && "${TEST_RESULT}" == "success") ]]; then
    OVERALL_ICON="🟢"
    OVERALL_STATUS="Passing"
    OVERALL_DESC="All quality gates, test suites, and regression suites passed."
    CI_INDICATOR="🟢 Passing"
elif [[ "${PIPELINE_RESULT}" =~ (failure|cancelled) || "${QUALITY_RESULT}" =~ (failure|cancelled) || "${TEST_RESULT}" =~ (failure|cancelled) ]]; then
    OVERALL_ICON="🔴"
    OVERALL_STATUS="Failing"
    OVERALL_DESC="One or more quality gates, test suites, or regression suites failed."
    CI_INDICATOR="🔴 Failing"
else
    OVERALL_ICON="ℹ️"
    OVERALL_STATUS="Completed (${PIPELINE_RESULT})"
    OVERALL_DESC="Workflow completed with status: ${PIPELINE_RESULT}."
    CI_INDICATOR="🔴 Failing"
fi

# Parse JaCoCo coverage if summary file or jacoco xml exists
COVERAGE_SUMMARY="Not available"
JACOCO_XML="${PROJECT_ROOT}/build/reports/jacoco/test/jacocoTestReport.xml"
CI_SUMMARY_SOURCE="${PROJECT_ROOT}/build/ci-summary.md"

if [[ -f "${CI_SUMMARY_SOURCE}" ]]; then
    COVERAGE_SUMMARY=$(grep "Coverage" "${CI_SUMMARY_SOURCE}" 2>/dev/null || true)
fi

if [[ -z "${COVERAGE_SUMMARY}" && -f "${JACOCO_XML}" ]]; then
    COVERAGE_LINES=()
    while IFS= read -r line; do
        if [[ "${line}" =~ type=\"([^\"]+)\"[[:space:]]+missed=\"([0-9]+)\"[[:space:]]+covered=\"([0-9]+)\" ]]; then
            ctype="${BASH_REMATCH[1]}"
            missed="${BASH_REMATCH[2]}"
            covered="${BASH_REMATCH[3]}"
            total=$((missed + covered))
            if (( total > 0 )); then
                pct=$(( (covered * 10000) / total ))
                pct_dec=$(( pct % 100 ))
                pct_int=$(( pct / 100 ))
                COVERAGE_LINES+=("  - **${ctype}**: ${pct_int}.${pct_dec}% (${covered}/${total})")
            fi
        fi
    done < <(grep '<counter type=' "${JACOCO_XML}" | tail -n 6)
    if [[ ${#COVERAGE_LINES[@]} -gt 0 ]]; then
        COVERAGE_SUMMARY=$(printf "%s\n" "${COVERAGE_LINES[@]}")
    fi
fi

# Categorize Changes
CATEGORIES=()
if git rev-parse --is-inside-work-tree >/dev/null 2>&1; then
    BASE_REF="origin/main"
    if ! git rev-parse --verify "${BASE_REF}" >/dev/null 2>&1; then
        BASE_REF="HEAD~1"
    fi

    CHANGED_FILES=$(git diff --name-only "${BASE_REF}...HEAD" 2>/dev/null || git diff --name-only HEAD~1 2>/dev/null || true)

    if [[ -n "${CHANGED_FILES}" ]]; then
        echo "${CHANGED_FILES}" | grep -q "^src/main/" && CATEGORIES+=("Core Application / Business Logic (\`src/main/\`)")
        echo "${CHANGED_FILES}" | grep -q "^src/test/" && CATEGORIES+=("Test Suites & Integration Tests (\`src/test/\`)")
        echo "${CHANGED_FILES}" | grep -q "^bruno/" && CATEGORIES+=("Bruno API Contract Specifications (\`bruno/\`)")
        echo "${CHANGED_FILES}" | grep -q "^\.github/" && CATEGORIES+=("GitHub Actions CI/CD Governance (\`.github/\`)")
        echo "${CHANGED_FILES}" | grep -q "build\.gradle\|settings\.gradle\|gradle/" && CATEGORIES+=("Build System & Dependencies (\`build.gradle\`)")
        echo "${CHANGED_FILES}" | grep -q "^deploy/" && CATEGORIES+=("Deployment & Infrastructure (\`deploy/\`)")
        echo "${CHANGED_FILES}" | grep -q "\.md$" && CATEGORIES+=("Documentation & Architecture Specifications")
    fi
fi

if [[ ${#CATEGORIES[@]} -eq 0 ]]; then
    CATEGORIES+=("General repository modifications")
fi

# Generate Clickable Links
RUN_URL=""
PR_DIFF_URL=""
COMMIT_URL="${SERVER_URL}/${REPOSITORY}/commit/${COMMIT_SHA}"

if [[ -n "${RUN_ID}" ]]; then
    RUN_URL="${SERVER_URL}/${REPOSITORY}/actions/runs/${RUN_ID}"
fi

if [[ -n "${PR_NUMBER}" ]]; then
    PR_DIFF_URL="${SERVER_URL}/${REPOSITORY}/pull/${PR_NUMBER}/files"
    if [[ -z "${PR_URL}" ]]; then
        PR_URL="${SERVER_URL}/${REPOSITORY}/pull/${PR_NUMBER}"
    fi
fi

# Build Workflow Summary Markdown for GitHub Actions Step Summary
{
    echo "# ${OVERALL_ICON} CI Workflow Execution: ${OVERALL_STATUS}"
    echo ""
    echo "> ${OVERALL_DESC}"
    echo ""
    echo "---"
    echo ""
    echo "## 📋 Change Summary & Motivation"
    echo ""

    if [[ "${EVENT_NAME}" == "pull_request" && -n "${PR_NUMBER}" ]]; then
        echo "- **Pull Request**: [#${PR_NUMBER} - ${PR_TITLE}](${PR_URL})"
        echo "- **Author**: @${PR_AUTHOR}"
        echo "- **Branch Target**: \`${PR_HEAD}\` ➔ \`${PR_BASE}\`"
        if [[ -n "${PR_BODY}" ]]; then
            CLEAN_DESC=$(echo "${PR_BODY}" | sed -e 's/<!--.*-->//g' | head -n 10 | sed -e '/^[[:space:]]*$/d')
            if [[ -n "${CLEAN_DESC}" ]]; then
                echo "- **PR Description**:"
                echo ""
                echo "${CLEAN_DESC}"
                echo ""
            fi
        fi
    else
        echo "- **Trigger Event**: \`${EVENT_NAME}\` on branch \`${REF_NAME}\`"
        echo "- **Latest Commit**: [\`${COMMIT_SHA_SHORT}\`](${COMMIT_URL}) by @${HEAD_COMMIT_AUTHOR}"
        echo "- **Commit Message**: ${HEAD_COMMIT_MESSAGE}"
    fi

    echo ""
    echo "### 🏷️ Categorized Component Impact"
    for cat in "${CATEGORIES[@]}"; do
        echo "- ${cat}"
    done

    echo ""
    echo "---"
    echo ""
    echo "## 🚦 Quality Gate Verification"
    echo ""
    echo "| Verification Scope | Result | Status |"
    echo "| :--- | :---: | :---: |"
    echo "| **Overall CI Pipeline** | \`${PIPELINE_RESULT}\` | ${OVERALL_ICON} ${OVERALL_STATUS} |"
    echo ""

    if [[ -f "${CI_SUMMARY_SOURCE}" ]]; then
        echo "### Detailed Verification Metrics"
        echo ""
        cat "${CI_SUMMARY_SOURCE}"
        echo ""
    elif [[ "${COVERAGE_SUMMARY}" != "Not available" ]]; then
        echo "### Coverage Metrics"
        echo "${COVERAGE_SUMMARY}"
        echo ""
    fi

    echo "---"
    echo ""
    echo "## 🔗 Quick Navigation Links"
    echo ""
    if [[ -n "${PR_URL}" ]]; then
        echo "- 📌 **[Pull Request #${PR_NUMBER}](${PR_URL})**"
    fi
    if [[ -n "${PR_DIFF_URL}" ]]; then
        echo "- 🔍 **[Inspect Pull Request Changes / Diff](${PR_DIFF_URL})**"
    fi
    echo "- 📦 **[Inspect Commit ${COMMIT_SHA_SHORT}](${COMMIT_URL})**"
    if [[ -n "${RUN_URL}" ]]; then
        echo "- ⚡ **[View Workflow Execution Logs (${RUN_ID})](${RUN_URL})**"
    fi
} > "${SUMMARY_FILE}"

# Output to terminal
cat "${SUMMARY_FILE}"

# Publish to GitHub Actions Step Summary if available
if [[ -n "${GITHUB_STEP_SUMMARY:-}" ]]; then
    cat "${SUMMARY_FILE}" >> "${GITHUB_STEP_SUMMARY}"
    log_info "Published consolidated summary to GitHub Actions Step Summary."
fi

# Sync CI Results into Pull Request description
if [[ "${EVENT_NAME}" == "pull_request" && -n "${PR_NUMBER}" && -n "${GITHUB_TOKEN:-}" ]]; then
    if command -v gh >/dev/null 2>&1; then
        log_info "Synchronizing CI results & Bruno metrics into Pull Request #${PR_NUMBER} description..."
        PR_BODY_TMP="$(mktemp "${TMPDIR:-/tmp}/template-pr-body.XXXXXX")"
        PR_UPDATED_TMP="$(mktemp "${TMPDIR:-/tmp}/template-pr-updated.XXXXXX")"
        trap 'rm -f "${PR_BODY_TMP:-}" "${PR_UPDATED_TMP:-}"' EXIT

        export PR_BODY_TMP PR_UPDATED_TMP PIPELINE_RESULT
        
        if GH_TOKEN="${GITHUB_TOKEN}" gh pr view "${PR_NUMBER}" --json body -q .body > "${PR_BODY_TMP}" 2>/dev/null; then
            python3 - << 'EOF'
import os, re, json

body_file = os.environ.get("PR_BODY_TMP")
out_file = os.environ.get("PR_UPDATED_TMP")
pipeline_result = os.environ.get("PIPELINE_RESULT", "unknown")
metrics_file = "build/ci-metrics.json"

with open(body_file, "r") as f:
    current_body = f.read()

metrics = {}
if os.path.exists(metrics_file):
    try:
        with open(metrics_file, "r") as f:
            metrics = json.load(f)
    except Exception:
        pass

passed = (pipeline_result == "success")
fmt_status = "🟢 Passed" if passed else "🔴 Failed"
comp_status = "🟢 Passed" if passed else "🔴 Failed"
test_status = "🟢 Passed" if passed else "🔴 Failed"
cov_status = "🟢 Passed" if passed else "🔴 Failed"

bruno = metrics.get("bruno_tests", {})
b_status = "🟢 Passed" if (passed and bruno.get("failed", 0) == 0) else "🔴 Failed"
b_reqs = bruno.get("requests", "-")
b_tests = bruno.get("tests", "-")
b_asserts = bruno.get("assertions", "-")
b_dur = bruno.get("duration", "-")

gates_block = f"""<!-- CI-GATES:START -->
### 🚦 Mandatory CI Gates
| Mandatory Check | Command / Verification | Status |
| :--- | :--- | :---: |
| **Code Formatting** | `./gradlew spotlessCheck` | {fmt_status} |
| **Compilation** | `./gradlew compileJava compileTestJava` | {comp_status} |
| **Automated Tests** | `./gradlew test` | {test_status} |
| **Coverage Verification** | `./gradlew jacocoTestCoverageVerification` | {cov_status} |

### 🐶 Bruno API Regression Results
| Metric | Result |
| :--- | :---: |
| **Status** | {b_status} |
| **Requests** | {b_reqs} |
| **Tests** | {b_tests} |
| **Assertions** | {b_asserts} |
| **Duration** | {b_dur} |
<!-- CI-GATES:END -->"""

updated = current_body

# Clean up older multi-block templates if present
if "<!-- REQUIREMENTS:START -->" in updated:
    updated = re.sub(r'<!-- REQUIREMENTS:START -->.*?<!-- REQUIREMENTS:END -->\s*(---\s*)?', '', updated, flags=re.DOTALL)
if "<!-- CI-WORKFLOW-RESULTS:START -->" in updated:
    updated = re.sub(r'<!-- CI-WORKFLOW-RESULTS:START -->.*?<!-- CI-WORKFLOW-RESULTS:END -->', lambda m: gates_block, updated, flags=re.DOTALL)
elif "<!-- CI-GATES:START -->" in updated:
    updated = re.sub(r'<!-- CI-GATES:START -->.*?<!-- CI-GATES:END -->', lambda m: gates_block, updated, flags=re.DOTALL)
elif "<!-- CI-STATUS:START -->" in updated:
    updated = re.sub(r'<!-- CI-STATUS:START -->.*?<!-- CI-STATUS:END -->', lambda m: gates_block, updated, flags=re.DOTALL)
else:
    updated = updated.rstrip() + "\n\n---\n\n" + gates_block + "\n"

with open(out_file, "w") as out:
    out.write(updated)
EOF
            if [[ -f "${PR_UPDATED_TMP}" ]]; then
                GH_TOKEN="${GITHUB_TOKEN}" gh pr edit "${PR_NUMBER}" --body-file "${PR_UPDATED_TMP}" >/dev/null 2>&1 || log_warn "Failed to update PR description"
                rm -f "${PR_UPDATED_TMP}"
                log_success "Updated PR #${PR_NUMBER} description with verified CI results and Bruno metrics."
            fi
        fi
        rm -f "${PR_BODY_TMP}"
    fi
fi

log_success "Workflow summary successfully generated at: ${SUMMARY_FILE}"
