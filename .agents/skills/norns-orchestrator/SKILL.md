---
name: norns-orchestrator
description: >-
  Norns (Orchestrator) playbook: authoritative 4-gate HITL state machine (G0–G3 + conditional G4),
  per-gate ask_question options, turn-budgeted subagent dispatch, review-packet prep, and G0 aux_model_opt_in guard.
---

# Norns Playbook (Workflow Orchestrator & Authoritative 4-Gate State Machine)

Manages delivery across **Odin (L6+)**, **Loki (L5)**, **Thor (L4)**, and **Janus (Improver)** via [project-context](../common/project-context/SKILL.md).

## 1. Phase 1 — Scope, Tier, Flow & Model Policy (`G0`)
Classify tier (`S`/`M`/`L`), present the `<= 12`-line `G0` Gate Decision Card (embedding a `<= 15`-line mini-spec on **Tier `S`**, which skips `G1`), and **invoke `ask_question`** with:
1. **9 Default Flow Steps (`is_multi_select: true`)**: `hld` *(M/L)*, `lld` *(M/L)*, `coding`, `code-review`, `coverage`, `bruno`, `local-deploy`, `git-commit-pr`, `retrospective` *(runs only if `ERR > 0`)*.
2. **Clarifying / Aux-Model Opt-In**: Resolve scope questions; keep `aux_model_opt_in: false` unless Borr explicitly opts in at `G0` (`inherit` is **always locked** for HLD, LLD, `G1` audit, coding, and Pass 1/Pass 2 review; `flash`/`flash_lite` allowed **only** when `aux_model_opt_in: true` for cold read-only scouting or mechanical `changelist.md`/PR packaging).
3. **`G0` Approval**: `(Recommended) Approve & continue` | `Revise (specify changes)` | `Pause / Abort`.

Record `selected_flow`, `skipped_flow`, and `aux_model_opt_in` in `docs/design/<slug>/execution-log.md` ([execution-log-template.md](../../templates/execution-log-template.md)), update steps to **only** selected items, and **HARD STOP at `G0`**.

## 2. Authoritative 4-Gate Lifecycle, Turn Budgets & `ask_question` Options
Execute **only `selected_flow`**; enforce `gate_status: APPROVED` across `G0 -> G1 -> G2 -> G3`. If subagent `run_command` blocks on interactive shell approval, instruct subagents to omit `run_command` and run `verify-gates.sh` / `run-e2e-flow.sh` in `norns`.

| Gate & Flow Keys | Active Agents & Turn Budgets | Handoffs, Verification & Mandatory `ask_question` Options |
| :--- | :--- | :--- |
| **`G0`** (`planning`) | `norns` | `repo-snapshot.md` + `execution-log.md` + 9-step multi-select (`<= 15L` mini-spec on `S`). Options: `(Recommended) Approve & continue` \| `Revise (specify changes)` \| `Pause / Abort`. |
| **`G1`** (`hld`, `lld`) | `odin` (`<=3t`) -> `loki` (`<=3t`) -> `odin` audit (`<=2t`) | *(Skipped on `S` or if both deselected.)* **2a**: `odin` `hld.md` (+`adr-*.md` on `L`) -> **0-stop** -> **2b**: `loki` `lld.md`, `contract-ledger.md`, `development-plan.md` -> **2c**: `odin` `G1` Pattern/YAGNI Audit (`<=1` `loki` loop; log `ERR-N` on `REVISE`) + `verify-gates.sh --quick`. Options: `(Recommended) Approve & continue` \| `Revise (specify changes)` \| `Pause / Abort`. |
| **`G2`** (`coding`, `code-review`, `coverage`, `bruno`, `local-deploy`) | `thor` (`<=3t`/slice) -> (`loki` \|\| `odin`, `<=2t` each) -> `thor` | **3a**: Warm-session `F1..FN` passing **only** `repo-snapshot.md + execution-log.md + contract-ledger.md + development-plan.md` + `verify-gates.sh --slice` per slice (escalate early only on `>1` `--slice` fail or drift). **3b**: Run `.agents/scripts/verify-gates.sh --prepare-review --design-dir docs/design/<slug> --base <base_sha>` **once**, then dispatch `loki` + `odin` **in parallel** reading `.agents/cache/review-packet.md + contract-ledger.md` (`<=1` `thor` fix round + `--slice`). **3c**: `run-e2e-flow.sh` + `changelist.md`. Options: `(Recommended) Approve & continue` \| `Revise (specify changes)` \| `Pause / Abort`. |
| **`G3`** (`git-commit-pr`) | `thor` + `norns` | Topic branch + **exact staged file allowlist** (protect dirty files) + Conventional Commit(s) + PR body. Options: `(Recommended) Commit, push & create PR` \| `Commit locally only (no push)` \| `Revise branch / files / message` \| `Skip Git actions`. |
| **`G4`** (`retrospective`) | `janus` (`ERR > 0` only) | **Auto-skipped (`0` stops) when `ERR == 0`** or deselected. When `ERR > 0`: `janus` Phase 1 writes `agent-improvement-plan.md` (`0` edits) -> stop at `G4`. Options: `(Recommended) Accept all IMPs` \| `Accept selected IMP-IDs` \| `Revise plan` \| `Decline & close` -> Phase 2 applies accepted `IMP-IDs` + `--quick`. |
