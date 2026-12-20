---
feature: <slug>
tier: S | M | L
gate: G2
gate_status: PENDING_HUMAN
approved_by: null
base_sha: <git-sha>
---
# Development Plan: [Feature / System Name]

- **Owner**: Loki (L5) | **Implementer**: Thor (L4) | **Parents**: `hld.md`, `lld.md`, `contract-ledger.md`
- **Rule**: Implement **one feature at a time**. Stop at **`G3.N`** after each slice with `verify-gates.sh --slice` proof (never start `N+1` early).

## Ordered Vertical Slices & Gate Status
- [ ] **F1** (`G3.1`): `[Slice title]` — LLD `[§X.Y]` | Gate: `PENDING`
- [ ] **F2** (`G3.2`): `[Slice title]` — LLD `[§X.Y]` | Gate: `PENDING`

## Slice Specifications
### F1: `[Title]`
- **Allowed Files (`[NEW]`/`[MOD]`)**: `[exact paths only — flag any extra file at G3.1]`
- **Tests (`>= 95%` FIRST)**: Happy/norm · BVA (`null`, blank, `min-1`, `min`, `max`, `max+1`) · Negative/`409`/`404`/BOLA(`401`/`403`)
- **Bruno (in-memory `bru.setVar` only)**: `[01-*-success.bru, ...]`
- **Verify**: `.agents/scripts/verify-gates.sh --slice --design-dir docs/design/<slug>`

## Gate G2 Sign-Off
- [ ] `gate_status: APPROVED` (with `lld.md` & `contract-ledger.md`) — Notes: `[...]`
