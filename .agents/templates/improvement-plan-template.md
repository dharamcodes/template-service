---
feature: <slug>
gate: G4
gate_status: PENDING_BORR
approved_by: null
approved_items: []
source_log: docs/design/<slug>/execution-log.md
---
# Agent Improvement Plan: [Feature / Run Name]

- **Owner**: Janus (Agent Improver) | **Orchestrator**: Norns | **Date**: `[YYYY-MM-DD]`
- **Errors Analyzed (`ERR > 0`)**: `[ERR-1..N]` | **Filtered Out (Transient/One-Off)**: `[None | ERR-X: reason]`
- **Boundary Guarantee**: Preserves existing responsibilities and nature of `odin`, `loki`, `thor`, and `norns`.

## 1. Proposed Improvements (`IMP-1..N`)
| ID | Target Agent / File (`path:line`) | Evidence (`ERR-N`) | Category | Summary of Proposed Change | Risk / Rollback |
| :-: | :--- | :-: | :--- | :--- | :--- |
| `IMP-1` | `[.agents/skills/.../SKILL.md:L12]` | `ERR-1` | `[Skill\|Template\|Script]` | `[concise surgical addition/fix]` | `Low / git revert` |

## 2. Exact Proposed Diffs / Edits
### `IMP-1` — `[Short Title]`
- **Target**: `[path:line]`
- **Root Cause**: `[why ERR-1 happened]`
- **Proposed Edit**:
  ```markdown
  [exact lines to add or refine]
  ```
- **Expected Impact**: `[prevents recurrence / saves tokens / tightens gate]`

## 3. Gate `G4` Borr (The Creator of All) Sign-Off
- [ ] `gate_status: APPROVED` — Accepted items: `[ALL | IMP-1, ... | DECLINED]` — Reviewer notes: `[...]`
