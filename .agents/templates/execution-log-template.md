---
feature: <slug>
tier: S | M | L
orchestrator: norns
selected_flow: [hld, lld, coding, code-review, coverage, bruno, local-deploy, git-commit-pr, retrospective]
skipped_flow: []
run_status: IN_PROGRESS | COMPLETED | ABORTED
janus_triggered: false
---
# Execution Log: [Feature / Task Name]

- **Started**: `[YYYY-MM-DD]` | **Base SHA**: `<git-sha>` | **Owner**: Norns (Orchestrator)
- **Approved Flow (`G0`)**: `[comma-separated selected_flow]` | **Skipped**: `[None | comma-separated skipped_flow]`

## 1. Gate Progression Tracker
| Gate | Flow Key | Owner | Status | Approved At / Notes |
| :-: | :--- | :--- | :---: | :--- |
| `G0` | `planning` | Norns | `PENDING` | `[tier, scope, selected_flow]` |
| `G1` | `hld` | Odin | `PENDING\|SKIPPED` | `[hld.md]` |
| `G2` | `lld` | Loki | `PENDING\|SKIPPED` | `[lld.md, contract-ledger.md, development-plan.md]` |
| `G3.1..N` | `coding` | Thor | `PENDING\|SKIPPED` | `[slices completed; bruno on/off]` |
| `G4` | `code-review` | Loki + Odin | `PENDING\|SKIPPED` | `[review pass / blockers]` |
| `G5` | `coverage\|bruno\|local-deploy` | Thor | `PENDING\|SKIPPED` | `[run-e2e-flow flags + changelist.md]` |
| `G6` | `git-commit-pr` | Thor | `PENDING\|SKIPPED` | `[branch + local commits]` |
| `G7` | `git-commit-pr` | Thor | `PENDING\|SKIPPED` | `[push / PR]` |
| `G8` | `retrospective` | Janus | `PENDING\|SKIPPED` | `[agent-improvement-plan.md]` |

## 2. Captured Errors, Blockers & Friction
> Norns appends every tool failure, `verify-gates.sh` failure, gate rejection/revision loop, Stage 4 `[BLOCKER]`, scope/contract drift, or retry here for Janus retrospective analysis.

| ID | Stage / Gate | Agent | Category | Symptom & Evidence (`file:line` / cmd output) | Resolution / Impact |
| :-: | :-: | :--- | :--- | :--- | :--- |
| `ERR-1` | `[Stage/Gate]` | `[odin\|loki\|thor\|norns]` | `[Skill\|Template\|Script\|Handoff\|Tooling]` | `[concise error/friction]` | `[how resolved + wasted turns/rework]` |

## 3. Janus Handoff Decision
- **Errors / Friction Count**: `0` *(if > 0, Norns invokes Janus for Stage 6 -> Gate `G8`)*
- **Improvement Plan**: `[None | docs/design/<slug>/agent-improvement-plan.md]`
