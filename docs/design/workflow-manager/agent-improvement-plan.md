---
feature: workflow-manager
gate: G8
gate_status: APPROVED
approved_by: human
approved_items: [IMP-1, IMP-2]
source_log: docs/design/workflow-manager/execution-log.md
---
# Agent Improvement Plan: Workflow Manager Retrospective

- **Owner**: Janus (Agent Improver) | **Orchestrator**: Norns | **Date**: `2026-12-21`
- **Errors Analyzed**: `ERR-1` | **Filtered Out (Transient/One-Off)**: `None`
- **Boundary Guarantee**: Preserves existing responsibilities and nature of `odin`, `loki`, `thor`, and `norns`.

## 1. Proposed Improvements (`IMP-1..2`)
| ID | Target Agent / File (`path:line`) | Evidence (`ERR-N`) | Category | Summary of Proposed Change | Risk / Rollback |
| :-: | :--- | :-: | :--- | :--- | :--- |
| `IMP-1` | `.agents/scripts/verify-gates.sh:491` | `ERR-1` | `Script` | Split `local log_file` onto its own line to fix bash 3.2 `label: unbound variable` under `set -u` | `Low / git revert` |
| `IMP-2` | `.agents/skills/thor-developer/SKILL.md:14` | `ERR-1` | `Skill` | Add concise non-login shell `JAVA_HOME`/SDKMAN guard note for direct targeted `./gradlew` commands | `Low / git revert` |

## 2. Exact Proposed Diffs / Edits

### `IMP-1` — Fix `local` Self-Reference in `verify-gates.sh` (`run_step`)
- **Target**: `.agents/scripts/verify-gates.sh:490-492`
- **Root Cause**: Under `set -euo pipefail` (`.agents/scripts/verify-gates.sh:6`), `local label="$1" cmd="$2" log_file="${CACHE_DIR}/${label}.log"` expands `${label}` before `label="$1"` is assigned in macOS bash 3.2 (all words in a single `local` builtin are expanded prior to assignment). This aborted `--slice` and `--full` modes with `label: unbound variable`, forcing Thor to fall back to manual Gradle commands. (By contrast, `.agents/scripts/run-e2e-flow.sh:80` avoided this by using `${1}`, and no other `local` self-references exist in either script.)
- **Proposed Edit**:
  ```diff
       run_step() {
  -        local label="$1" cmd="$2" log_file="${CACHE_DIR}/${label}.log"
  +        local label="$1" cmd="$2"
  +        local log_file="${CACHE_DIR}/${label}.log"
           mkdir -p "${CACHE_DIR}"
  ```
- **Expected Impact**: Restores deterministic `.agents/scripts/verify-gates.sh --slice` and `--full` execution on macOS bash 3.2+ and eliminates manual Gradle fallback during `G3.N`.

### `IMP-2` — Document Non-Login Shell `JAVA_HOME` / SDKMAN Fallback for Direct Gradle Runs
- **Target**: `.agents/skills/thor-developer/SKILL.md:14`
- **Root Cause**: While `.agents/scripts/verify-gates.sh:51-57` and `.agents/scripts/run-e2e-flow.sh:47-53` already auto-detect `${HOME}/.sdkman/candidates/java/current` when `JAVA_HOME` is unset, Thor's Stage 3 Step 4 instructs running targeted unit tests + formatter directly (`./gradlew ...`). In non-login subagent shells on macOS, `~/.zshrc` is not sourced, leaving `JAVA_HOME` unset and `/usr/bin/java` failing with `Unable to locate a Java Runtime`.
- **Proposed Edit**:
  ```diff
  -4. **Slice Gate**: Run targeted unit test + formatter, then `.agents/scripts/verify-gates.sh --slice --design-dir docs/design/<slug>`. Tick `[x]` in `development-plan.md` and update `contract-ledger.md`.
  +4. **Slice Gate**: Run targeted unit test + formatter *(if `JAVA_HOME` is unset in a non-login shell, export `JAVA_HOME="${HOME}/.sdkman/candidates/java/current"` when present)*, then `.agents/scripts/verify-gates.sh --slice --design-dir docs/design/<slug>`. Tick `[x]` in `development-plan.md` and update `contract-ledger.md`.
  ```
- **Expected Impact**: Prevents first-try Gradle failures and retry token burn when Thor executes targeted unit tests outside `verify-gates.sh` on macOS/SDKMAN environments.

## 3. Gate `G8` Human Sign-Off
- [ ] `gate_status: APPROVED` — Accepted items: `[ALL | IMP-1, ... | DECLINED]` — Reviewer notes: `[...]`
