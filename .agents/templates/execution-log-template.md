---
feature: <slug>
tier: S | M | L
orchestrator: norns
run_status: IN_PROGRESS | COMPLETED | ABORTED
janus_triggered: false
---
# Execution Log: [Feature / Task Name]

- **Started**: `[YYYY-MM-DD]` | **Base SHA**: `<git-sha>` | **Owner**: Norns (Orchestrator)

## 1. Gate Progression Tracker
| Gate | Owner | Status | Approved At / Notes |
| :-: | :--- | :---: | :--- |
| `G0` | Norns | `PENDING` | `[tier, scope]` |
| `G1` | Odin | `PENDING\|SKIPPED` | `[hld.md]` |
| `G2` | Loki | `PENDING` | `[lld.md, contract-ledger.md, development-plan.md]` |
| `G3.1..N` | Thor | `PENDING` | `[slices completed]` |
| `G4` | Loki + Odin | `PENDING` | `[review pass / blockers]` |
| `G5` | Thor | `PENDING` | `[changelist.md]` |
| `G6` | Thor | `PENDING` | `[branch + local commits]` |
| `G7` | Thor | `PENDING` | `[push / PR]` |
| `G8` | Janus | `PENDING\|SKIPPED` | `[agent-improvement-plan.md]` |

## 2. Captured Errors, Blockers & Friction
> Norns appends every tool failure, `verify-gates.sh` failure, gate rejection/revision loop, Stage 4 `[BLOCKER]`, scope/contract drift, or retry here for Janus retrospective analysis.

| ID | Stage / Gate | Agent | Category | Symptom & Evidence (`file:line` / cmd output) | Resolution / Impact |
| :-: | :-: | :--- | :--- | :--- | :--- |
| `ERR-1` | `[Stage/Gate]` | `[odin\|loki\|thor\|norns]` | `[Skill\|Template\|Script\|Handoff\|Tooling]` | `[concise error/friction]` | `[how resolved + wasted turns/rework]` |

## 3. Janus Handoff Decision
- **Errors / Friction Count**: `0` *(if > 0, Norns invokes Janus for Stage 6 -> Gate `G8`)*
- **Improvement Plan**: `[None | docs/design/<slug>/agent-improvement-plan.md]`
