#!/usr/bin/env bash
#
# Marks Pull Request CI Checks & Bruno Test Results as Computing / In Progress (Yellow 🟡) when workflow starts.
#

set -Eeuo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=.github/scripts/ci/common.sh
source "${SCRIPT_DIR}/common.sh"

cd "${PROJECT_ROOT}"

PR_NUMBER="${PR_NUMBER:-${GITHUB_EVENT_PULL_REQUEST_NUMBER:-}}"
RUN_ID="${RUN_ID:-${GITHUB_RUN_ID:-}}"
GITHUB_TOKEN="${GITHUB_TOKEN:-}"

if [[ -z "${PR_NUMBER}" || -z "${GITHUB_TOKEN}" ]]; then
    log_info "No PR_NUMBER or GITHUB_TOKEN present; skipping computing status update."
    exit 0
fi

if ! command -v gh >/dev/null 2>&1; then
    log_warn "GitHub CLI (gh) not available; skipping computing status update."
    exit 0
fi

log_info "Marking PR #${PR_NUMBER} checks as Computing (Yellow 🟡)..."

PR_BODY_TMP="$(mktemp "${TMPDIR:-/tmp}/template-pr-computing.XXXXXX")"
PR_OUT_TMP="$(mktemp "${TMPDIR:-/tmp}/template-pr-computing-out.XXXXXX")"
trap 'rm -f "${PR_BODY_TMP:-}" "${PR_OUT_TMP:-}"' EXIT

export PR_BODY_TMP PR_OUT_TMP RUN_ID

if GH_TOKEN="${GITHUB_TOKEN}" gh pr view "${PR_NUMBER}" --json body -q .body > "${PR_BODY_TMP}" 2>/dev/null; then
    python3 - << 'EOF'
import os, re

body_file = os.environ.get("PR_BODY_TMP")
out_file = os.environ.get("PR_OUT_TMP")

with open(body_file, "r") as f:
    current_body = f.read()

yellow_ci = """<!-- CI-GATES:START -->
### 🚦 Mandatory CI Gates
| Mandatory Check | Command / Verification | Status |
| :--- | :--- | :---: |
| **Code Formatting** | `./gradlew spotlessCheck` | 🟡 Computing... |
| **Compilation** | `./gradlew compileJava compileTestJava` | 🟡 Computing... |
| **Automated Tests** | `./gradlew test` | 🟡 Computing... |
| **Coverage Verification** | `./gradlew jacocoTestCoverageVerification` | 🟡 Computing... |

### 🐶 Bruno API Regression Results
| Metric | Result |
| :--- | :---: |
| **Status** | 🟡 Computing... |
| **Requests** | Computing... |
| **Tests** | Computing... |
| **Assertions** | Computing... |
| **Duration** | Computing... |
<!-- CI-GATES:END -->"""

updated = current_body

# Clean up older multi-block templates if present
if "<!-- REQUIREMENTS:START -->" in updated:
    updated = re.sub(r'<!-- REQUIREMENTS:START -->.*?<!-- REQUIREMENTS:END -->\s*(---\s*)?', '', updated, flags=re.DOTALL)
if "<!-- CI-WORKFLOW-RESULTS:START -->" in updated:
    updated = re.sub(r'<!-- CI-WORKFLOW-RESULTS:START -->.*?<!-- CI-WORKFLOW-RESULTS:END -->', lambda m: yellow_ci, updated, flags=re.DOTALL)
elif "<!-- CI-GATES:START -->" in updated:
    updated = re.sub(r'<!-- CI-GATES:START -->.*?<!-- CI-GATES:END -->', lambda m: yellow_ci, updated, flags=re.DOTALL)
elif "<!-- CI-STATUS:START -->" in updated:
    updated = re.sub(r'<!-- CI-STATUS:START -->.*?<!-- CI-STATUS:END -->', lambda m: yellow_ci, updated, flags=re.DOTALL)
else:
    updated = updated.rstrip() + "\n\n---\n\n" + yellow_ci + "\n"

with open(out_file, "w") as out:
    out.write(updated)
EOF

    if [[ -f "${PR_OUT_TMP}" ]]; then
        GH_TOKEN="${GITHUB_TOKEN}" gh pr edit "${PR_NUMBER}" --body-file "${PR_OUT_TMP}" >/dev/null 2>&1 || log_warn "Could not update PR description to computing"
        rm -f "${PR_OUT_TMP}"
        log_success "Updated PR #${PR_NUMBER} status to Computing (Yellow 🟡)."
    fi
    rm -f "${PR_BODY_TMP}"
fi
