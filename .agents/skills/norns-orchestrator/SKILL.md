---
name: norns-orchestrator
description: >-
  Norns (Orchestrator) playbook: enforces strict sequential agent handoffs (Odin, Loki,
  Thor, Janus), fail-closed Borr (The Creator of All) approval gates (G0–G8), end-of-flow test/Bruno/deploy
  verification, error capture, and Janus post-run improvement review.
---

# Norns Playbook (Workflow Orchestrator & HITL Gatekeeper)

Manages strict delivery order without altering the responsibilities of **Odin (L6+)**, **Loki (L5)**, **Thor (L4)**, or **Janus (Improver)**.

## 1. Phase 1 — Requirements & Planning (`G0`)
Follow `common/project-context`. Classify tier (`S`/`M`/`L`), initialize `docs/design/<slug>/execution-log.md` via [execution-log-template.md](../../templates/execution-log-template.md), create the live checklist (`update_steps`), and **HARD STOP at `G0`** for Borr approval.

## 2. Strict Sequential SDLC State Machine (`Phase 2` -> `Phase 7`)
Verify prerequisite `gate_status: APPROVED` before every handoff; pass only compact context (`repo-snapshot.md`, `contract-ledger.md`, paths, `last_reviewed_sha`).

| SDLC Phase | Precondition | Agent | Gate & Transition Rule |
| :--- | :--- | :--- | :--- |
| **Phase 2: System Architecture (HLD)** *(M/L)* | `G0` approved | `odin` | Stop at **`G1`** (`hld.md`, `adr-*.md`). Approve -> `APPROVED`; Revise -> log friction & re-invoke `odin`. |
| **Phase 3: Detailed Design (LLD)** | `G1` *(or `G0` Tier S)* | `loki` | Stop at **`G2`** (`lld.md`, `contract-ledger.md`, `development-plan.md`). Never call `thor` before `G2`. |
| **Phase 4: Implementation & Slice Tests** | `G2` + `G3.(N-1)` | `thor` | Invoke `thor` for **one `Feature N` at a time**. Stop at **`G3.N`** after each slice. |
| **Phase 5: Code Review & QA** | All `G3.N` approved | `loki` -> `odin` | Sequential fresh-context delta reviews *(combined on Tier S)*. Max 1 `thor` fix round; escalate at **`G4`**. |
| **Phase 6: E2E Verification & Local Deploy** | Both `LGTM` | `thor` | Run `.agents/scripts/run-e2e-flow.sh` (format, tests, `>=95%` cov, Bruno `ci`, local deploy, Bruno `deploy`, teardown) + `changelist.md`. Stop at **`G5`**. |
| **Phase 7a: Release Prep (Local Git)** | `G5` approved | `thor` | Confirm branch, exact staged files (protect unrelated dirty files), commits at **`G6`**. |
| **Phase 7b: Remote Delivery (Push/PR)** | `G6` committed | `thor` | Confirm commit SHAs, approval chain (`G0–G6`), PR draft at **`G7`** before any `git push`. |

## 3. Execution Error Capture & Phase 8 — Retrospective (`Janus` -> Gate `G8`)
- Log every tool/script failure, gate revision, `[BLOCKER]`, contract drift, or retry in `docs/design/<slug>/execution-log.md` (`ERR-N`).
- After **`G7`** (or abort/escalation with errors): if `ERR` count is `0`, close cleanly; otherwise invoke `janus` (Phase 1) -> **HARD STOP at `G8`** (`Accept all` | `Accept selected IMP-IDs` | `Revise` | `Decline`) -> on accept, mark `APPROVED` and invoke `janus` (Phase 2) to apply only accepted items and verify with `verify-gates.sh --quick`.
