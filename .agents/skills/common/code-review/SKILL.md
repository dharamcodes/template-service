---
name: code-review
description: >-
  Common evidence-based delta code review rubric, Pass 1 (Loki) & Pass 2 (Odin)
  checklists, and G4/G5 escalation guard.
---

# Common: Delta Code Review Protocol

Deep rubric (on-demand only): [code-review-guide.md](../../../references/code-review-guide.md).

- **Fresh Context Inputs**: Read **only** (a) `verify-gates.sh` / `run-e2e-flow.sh` output, (b) `contract-ledger.md`, (c) `git diff <base>..HEAD` (or `<last_reviewed_sha>..HEAD` on re-review). Verify claims against actual diff hunks.
- **Format & Verdict**: Tag findings `[BLOCKER | SUGGESTION | NIT] path:L1-L2 — Issue | Why | Fix`. Grant `LGTM` when zero `[BLOCKER]`s remain (never block on `[NIT]` alone).
- **Pass 1 — Loki (L5: LLD & Craft)**: `PASS|FAIL|N/A` on slice scope (no unused pkg/dep) · BVA/concurrency/idempotency/`409` · Clean Code/SOLID/mappers · ESR indexes/no N+1/paging `1..100` · Auth/BOLA/CRLF logs · `>= 95%` FIRST tests & Bruno (env clean) · Formatter.
- **Pass 2 — Odin (L6+: Architecture & Risk)**: `PASS|FAIL|N/A` on HLD/ADR/Non-Goals · 3-way parity (Code <-> Spec <-> Bruno) · Expand-contract & rollback · SLOs/timeouts/probes/metrics · STRIDE/CVE SLA · Loki `LGTM` *(Tier `S`: combined pass allowed)*.
- **G4 -> G5 Guard**: Max **1** autonomous fix round; escalate persistent blockers, design changes, or waivers at **`G4`**. On dual `LGTM` + passing end-of-flow verification, record `last_reviewed_sha` in `changelist.md` and pause at **`G5`**.
