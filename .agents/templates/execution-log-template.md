---
feature: <slug>
tier: S | M | L
orchestrator: norns
selected_flow: [hld, lld, coding, code-review, coverage, bruno, local-deploy, git-commit-pr, retrospective]
skipped_flow: []
aux_model_opt_in: false
run_status: IN_PROGRESS | COMPLETED | ABORTED
janus_triggered: false
---
# Execution Log: [Feature / Task Name]

- **Started**: `[YYYY-MM-DD]` | **Base SHA**: `<git-sha>` | **Owner**: Norns (Orchestrator)
- **Approved Flow (`G0`)**: `[comma-separated selected_flow]` | **Skipped**: `[None | comma-separated skipped_flow]`
- **Model Policy (`G0`)**: `aux_model_opt_in: false` *(`inherit` locked for HLD/LLD/`G1` audit/coding/review; `flash` allowed only when `true` for cold scouting or CL/PR packaging)*

## 1. 4-Gate Progression Tracker (`G0–G3` + Conditional `G4`)
| Gate | Flow Keys | Active Agents | Status | Approved At / Notes |
| :-: | :--- | :--- | :---: | :--- |
| `G0` | `planning` | Norns | `PENDING` | `[tier, scope, selected_flow; <=15-line mini-spec on Tier S]` |
| `G1` | `hld`, `lld` | Odin -> Loki -> Odin Audit | `PENDING\|SKIPPED` | `[hld.md -> 0-stop -> lld.md, contract-ledger.md, development-plan.md + Odin G1 audit]` |
| `G2` | `coding`, `code-review`, `coverage`, `bruno`, `local-deploy` | Thor -> (Loki \|\| Odin) -> Thor | `PENDING\|SKIPPED` | `[warm F1..FN --slice + parallel review + run-e2e-flow.sh + changelist.md]` |
| `G3` | `git-commit-pr` | Thor + Norns | `PENDING\|SKIPPED` | `[branch + exact staged files + commit/push/PR action]` |
| `G4` | `retrospective` | Janus | `SKIPPED (0 errors)\|PENDING` | `[auto-skipped when ERR == 0; agent-improvement-plan.md only if ERR > 0]` |

## 2. Captured Errors, Blockers & Friction
> Norns appends every tool failure, `verify-gates.sh` failure, gate rejection/revision loop, `[BLOCKER]`, scope/contract drift, or retry here for conditional Janus `G4` analysis.

| ID | Phase / Gate | Agent | Category | Symptom & Evidence (`file:line` / cmd output) | Resolution / Impact |
| :-: | :-: | :--- | :--- | :--- | :--- |
| `ERR-1` | `[Phase/Gate]` | `[odin\|loki\|thor\|norns]` | `[Skill\|Template\|Script\|Handoff\|Tooling]` | `[concise error/friction]` | `[how resolved + wasted turns/rework]` |

## 3. Conditional Janus `G4` Decision
- **Errors / Friction Count**: `0` *(when `0`, `G4` is auto-skipped with `0` human stops; when `> 0` and `retrospective` selected, Norns invokes Janus -> Gate `G4`)*
- **Improvement Plan**: `[None | docs/design/<slug>/agent-improvement-plan.md]`
