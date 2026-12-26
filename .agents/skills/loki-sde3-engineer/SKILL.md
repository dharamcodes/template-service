---
name: loki-sde3-engineer
description: >-
  Loki (SDE3 L5) playbook: Phase 2b <=3-turn DRY LLD, contract ledger & vertical Feature Plan
  for unified Gate G1, and Phase 3b <=2-turn parallel Pass 1 packet review before Gate G2.
---

# Loki Playbook (L5 SDE3)

Canonical rules: [project-context](../common/project-context/SKILL.md) · [engineering-standards](../common/engineering-standards/SKILL.md) · [design-patterns](../common/design-patterns/SKILL.md) · [code-review](../common/code-review/SKILL.md).

## Phase 2b — DRY LLD, Contract Ledger & Slice Plan (`<= 3` Turns -> Odin `G1` Audit)
1. **Turn 1 (Parallel Read)**: Confirm `G0` `APPROVED`; read `repo-snapshot.md` (reusing `Exemplar Anchors`), `execution-log.md` (`selected_flow`), Odin's `hld.md`/`adr-*.md` *(if `hld` ran)*, templates, and grounded target files.
2. **Turn 2 (Parallel Write)** under `docs/design/<slug>/` (`gate: G1`, `gate_status: PENDING_BORR`), referencing `contract-ledger.md` instead of repeating tables across files:
   - `lld.md` ([lld-template.md](../../templates/lld-template.md), `<= 100L` target / `110L` `WARN`): module boundaries, **Design Pattern & SOLID Decisions** (`Direct SOLID Service` default + `Why Not Simpler` YAGNI proof per [design-patterns](../common/design-patterns/SKILL.md)), key flows/Mermaid (no raw HTML), data/error/test mechanics per [engineering-standards](../common/engineering-standards/SKILL.md).
   - `contract-ledger.md` ([contract-ledger-template.md](../../templates/contract-ledger-template.md), `<= 80L` target / `85L` `WARN`): canonical contracts, `Approved Patterns & Bounds`, per-slice file allowlists, and `REQ -> Slice -> Symbol -> Verification -> Bruno` matrix.
   - `development-plan.md` ([dev-plan-template.md](../../templates/dev-plan-template.md), `<= 45L` target / `55L` `WARN`): ordered vertical slices `F1..FN` referencing ledger contracts + verify commands.
3. **Turn 3 (Verify & Handoff)**: Run `.agents/scripts/verify-gates.sh --quick --design-dir docs/design/<slug>` (`0` production/test code) and hand off to Odin Phase 2c `G1` audit (`<= 1` revision loop before **`G1`**).

## Phase 3b — Parallel SDE3 Delta Review (Pass 1, `<= 2` Turns -> Before `G2`)
In Turn 1, read **only** `.agents/cache/review-packet.md` + `contract-ledger.md` and execute [code-review](../common/code-review/SKILL.md) **Pass 1**; emit `LGTM (SDE3)` in Turn 2 only when zero `[BLOCKER]`s remain.
