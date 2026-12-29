---
name: code-review
description: >-
  Parallel <=2-turn delta code review protocol consuming review-packet.md + contract-ledger.md,
  Pass 1 (Loki) & Pass 2 (Odin) focus splits, and Phase 3b -> G2 escalation guard.
---

# Common: Parallel Delta Code Review Protocol (Phase 3b -> `G2`)

Canonical rules: [project-context](../project-context/SKILL.md) · [engineering-standards](../engineering-standards/SKILL.md) · [design-patterns](../design-patterns/SKILL.md) · Deep rubric (on-demand): [code-review-guide.md](../../../references/code-review-guide.md).

- **Packet-First `<= 2`-Turn Dispatch**: Norns runs `.agents/scripts/verify-gates.sh --prepare-review` once, then invokes **Pass 1 (`Loki`)** and **Pass 2 (`Odin`)** **in parallel** *(single combined pass on Tier `S`)*. In **Turn 1**, each reviewer reads **only** `.agents/cache/review-packet.md` and `contract-ledger.md` (do not re-run `git diff` or read `hld.md`/`lld.md`; perform a targeted file range-read only if a diff hunk needs surrounding lines). In **Turn 2**, emit the verdict grounded in actual diff hunks.
- **Finding Tag & Verdict**: `[BLOCKER | SUGGESTION | NIT] path:L1-L2 — Issue | Why | Fix`. Grant `LGTM` when zero `[BLOCKER]`s remain (soft `DesignDocs` line-budget `WARN`s and `[NIT]`s do not block unless hiding contract drift).
- **Pass 1 — Loki (L5 Craft, Contracts & Patterns)**: Verify slice file allowlist · `contract-ledger.md` contract/pattern fidelity ([design-patterns](../design-patterns/SKILL.md)) · Clean Code structural bounds, BVA/idempotency/`409`, ESR/paging, auth/BOLA/CRLF logs, `>= 95%` FIRST tests, Bruno env cleanliness & formatter ([engineering-standards](../engineering-standards/SKILL.md)).
- **Pass 2 — Odin (L6+ Architecture, Drift & Risk)**: Verify Non-Goals/ADR boundaries · zero pattern or YAGNI `< 2`-variant drift vs `contract-ledger.md` ([design-patterns](../design-patterns/SKILL.md)) · 3-way parity (Code <-> Spec <-> Bruno) · expand-contract/rollback, timeouts/probes/metrics & STRIDE ([engineering-standards](../engineering-standards/SKILL.md)).
- **Phase 3b -> `G2` Guard**: Max **1** autonomous `Thor` fix round + `verify-gates.sh --slice` + re-prepared `review-packet.md` (`--base <last_reviewed_sha>`); escalate unresolved `[BLOCKER]`s or design waivers to Borr. On dual `LGTM`, advance to Phase 3c (`run-e2e-flow.sh` + `changelist.md`) -> **`G2`**.
