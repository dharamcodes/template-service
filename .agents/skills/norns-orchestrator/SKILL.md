---
name: norns-orchestrator
description: >-
  Norns (Orchestrator) playbook: enforces strict sequential agent handoffs (Odin, Loki,
  Thor, Janus), fail-closed Borr (The Creator of All) approval gates (G0–G8), end-of-flow test/Bruno/deploy
  verification, error capture, and Janus post-run improvement review.
---

# Norns Playbook (Workflow Orchestrator & HITL Gatekeeper)

Manages strict delivery order without altering the responsibilities of **Odin (L6+)**, **Loki (L5)**, **Thor (L4)**, or **Janus (Improver)**.

## 1. Phase 1 — Requirements, Planning & Flow Selection (`G0`)
Follow `common/project-context`. Classify tier (`S`/`M`/`L`) and **before invoking any downstream agent**, present the `G0` Gate Decision Card (with all default SDLC flow steps) and **MUST invoke `ask_question`** with: (a) a multi-select question (`is_multi_select: true`) for Borr to pick which flow steps to incorporate, (b) any open clarifying questions, and (c) the `G0` approval decision (`(Recommended) Approve & continue` | `Revise (specify changes)` | `Pause / Abort`) — **never** ask Borr to type approvals in chat:
1. `hld` — **Phase 2: HLD & ADRs** (`G1`, Odin) *(default: ON for M/L, OFF for S)*
2. `lld` — **Phase 3: LLD, Contract Ledger & Slice Plan** (`G2`, Loki + Odin `G2` pattern audit on Tier `M`/`L`) *(default: ON)*
3. `coding` — **Phase 4: Coding & Slice Unit Tests** (`G3.N`, Thor) *(default: ON)*
4. `code-review` — **Phase 5: Code Review & QA** (`G4`, Loki + Odin) *(default: ON)*
5. `coverage` — **Coverage Gate (`>=95%`)** (`G5`, Thor) *(default: ON)*
6. `bruno` — **Bruno Regression Tests (`ci` / `deploy`)** (`G3.N` / `G5`, Thor) *(default: ON)*
7. `local-deploy` — **Local Full-Stack Deploy & Teardown** (`G5`, Thor) *(default: ON)*
8. `git-commit-pr` — **Local Git Commit (`G6`) & Push/PR (`G7`)** (Thor) *(default: ON)*
9. `retrospective` — **Phase 8: Retrospective & Improvement** (`G8`, Janus, if errors logged) *(default: ON)*

Record the Borr-approved `selected_flow` in `docs/design/<slug>/execution-log.md` via [execution-log-template.md](../../templates/execution-log-template.md), mark unselected steps `SKIPPED (deselected at G0)`, create the live checklist (`update_steps`) containing **only** selected steps, and **HARD STOP at `G0`** until Borr approves scope + flow via the `ask_question` form.

## 2. Strict Sequential SDLC State Machine (`Phase 2` -> `Phase 7`)
Execute **only steps present in `selected_flow`**; skip any deselected step (advance directly to the next selected step's precondition using the last approved gate). Verify prerequisite `gate_status: APPROVED` before every handoff; pass only compact context (`repo-snapshot.md`, `execution-log.md` `selected_flow`, `contract-ledger.md` if `lld` ran, paths, `last_reviewed_sha`); if subagent `run_command` blocks on interactive shell approval, instruct subagents to skip `run_command` and run `verify-gates.sh` directly in the parent `norns` session upon return.
**Mandatory Approval Form Rule**: At **every** selected gate stop (`G1–G7`), display the subagent's `<= 12`-line Gate Decision Card AND **immediately invoke `ask_question`** with selectable options (`(Recommended) Approve & continue` | `Revise (specify changes)` | `Pause / Abort`) — **never** ask Borr to type `Approve` in chat.

| SDLC Phase (Flow Key) | Precondition | Agent | Gate & Transition Rule |
| :--- | :--- | :--- | :--- |
| **Phase 2: System Architecture (HLD)** (`hld`) | `G0` approved | `odin` | Stop at **`G1`** (`hld.md`, `adr-*.md`). Skip if `hld` deselected. |
| **Phase 3: Detailed Design (LLD)** (`lld`) | `G1` *(or `G0` if `hld` skipped)* | `loki` *(-> `odin` on Tier `M`/`L`)* | `loki` drafts `lld.md`, `contract-ledger.md`, `development-plan.md`; on Tier `M`/`L` *(skip on Tier `S`)*, invoke `odin` for `G2` Pattern & YAGNI Audit (`PASS \| REVISE`; max **1** `loki` revision loop + log `ERR-N` on `REVISE`) before stopping at **`G2`** for Borr. Skip if `lld` deselected. |
| **Phase 4: Implementation & Slice Tests** (`coding`) | `G2` *(or last approved `G0`/`G1`)* | `thor` | Invoke `thor` for **one `Feature N` at a time** (omit Bruno if `bruno` deselected). Stop at **`G3.N`**. Skip if `coding` deselected. |
| **Phase 5: Code Review & QA** (`code-review`) | `G3.N` *(or last approved)* | `loki` -> `odin` | Sequential fresh-context delta reviews *(combined on Tier S)*. Max 1 `thor` fix round; escalate at **`G4`**. Skip if `code-review` deselected. |
| **Phase 6: E2E Verification & Local Deploy** (`coverage`\|`bruno`\|`local-deploy`) | `G4` *(or last approved)* | `thor` | Run `.agents/scripts/run-e2e-flow.sh` passing `--skip-coverage`, `--skip-bruno`, and/or `--skip-deploy` for any deselected step + `changelist.md`. Stop at **`G5`**. Skip if all E2E/verify steps deselected. |
| **Phase 7a: Release Prep (Local Git)** (`git-commit-pr`) | `G5` *(or last approved)* | `thor` | Confirm branch, exact staged files (protect unrelated dirty files), commits at **`G6`**. Skip if `git-commit-pr` deselected. |
| **Phase 7b: Remote Delivery (Push/PR)** (`git-commit-pr`) | `G6` committed | `thor` | Confirm commit SHAs, approval chain, PR draft at **`G7`** before any `git push`. Skip if `git-commit-pr` deselected. |

## 3. Execution Error Capture & Phase 8 — Retrospective (`Janus` -> Gate `G8`)
- Log every tool/script failure, gate revision, `[BLOCKER]`, contract drift, or retry in `docs/design/<slug>/execution-log.md` (`ERR-N`).
- After the final selected phase (or abort/escalation with errors): if `retrospective` was deselected at `G0` or `ERR` count is `0`, close cleanly; otherwise invoke `janus` (Phase 1) -> **HARD STOP at `G8`**: present the `G8` Gate Decision Card and **MUST invoke `ask_question`** (`(Recommended) Accept all IMPs` | `Accept selected IMP-IDs` | `Revise plan` | `Decline & close`) -> on accept, mark `APPROVED` and invoke `janus` (Phase 2) to apply only accepted items and verify with `verify-gates.sh --quick`.
