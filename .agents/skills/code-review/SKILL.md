---
name: code-review
description: >-
  Evidence-based code review rubric, delta re-review protocol, and Human CL packaging
  for Loki (L5), Odin (L6+), and Thor. See references/code-review-guide.md on demand.
---

# Code Review Protocol (Evidence-Based · Delta-Scoped)

Deep rubric (on-demand only): [code-review-guide.md](../../references/code-review-guide.md).

## 1. Inputs & Anti-Hallucination Rule
Run in fresh context reading **only**: (a) `verify-gates.sh` output, (b) `contract-ledger.md`, (c) `git diff <base>..HEAD` (or `<last_reviewed_sha>..HEAD` on re-review). Never trust prose self-reports; verify claims against actual diff hunks and test evidence.

## 2. Comment Format & Severity
Approve (`LGTM`) when code health clearly improves and zero `[BLOCKER]` items remain. Facts/invariants beat style taste; never withhold `LGTM` for `[NIT]` alone.
```text
[BLOCKER | SUGGESTION | NIT] path/to/File:L42-L55 — <Issue>
Why: <Defect, invariant breach, security/perf hazard>
Fix: <Concrete remediation>
```

## 3. Pass Checklists (Emit Compact `PASS | FAIL | N/A` Table)
- **Pass 1 — Loki (L5: LLD & Craft)**: LLD/slice scope (no unused pkg/dep) · Edge cases/BVA/concurrency/idempotency/`409` · Clean Code/SOLID/immutability/strict mappers · ESR indexes/no N+1/pagination `1..100` · Auth/BOLA/CRLF logs/no secrets · `>= 95%` FIRST tests & Bruno (env clean) · Formatter clean.
- **Pass 2 — Odin (L6+: Architecture & Risk)**: HLD/ADR/DDD purity & Non-Goals · 3-way parity (Code <-> Spec <-> Bruno) · Expand-contract compat & rollback · SLOs/timeouts/probes/low-cardinality metrics · STRIDE/BOLA/CVE SLA (`Crit<24h`, `High<72h`) · Loki `LGTM` *(Tier `S`: combined single L5/L6 pass allowed)*.

## 4. Escalation & Remediation Guard (`G4` -> `G5`)
- **Max 1 autonomous fix round**: If any `[BLOCKER]` persists, requires a design change, or a `[SUGGESTION]` is waived, **stop and escalate at `G4`** to the human.
- Once zero `[BLOCKER]`s remain and `verify-gates.sh --full` passes, update `last_reviewed_sha` + verdicts in `changelist.md` and pause at **`G5`** (Final Human CL Approval).
