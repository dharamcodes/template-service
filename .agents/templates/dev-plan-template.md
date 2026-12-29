---
feature: <slug>
tier: S | M | L
gate: G1
gate_status: PENDING_BORR
approved_by: null
base_sha: <git-sha>
---
# Development Plan: [Feature / System Name] (`<= 45L` Target)

> **Warm-Session Rule**: Deliver `F1..FN` sequentially in one warm session (`<= 3` turns/slice, reading `repo-snapshot.md + execution-log.md + contract-ledger.md + development-plan.md` only) (`DesignDocs` soft `WARN` > `55L`). Escalate early to Borr **only** on `> 1` `--slice` failure or contract drift.

- **Owner**: Loki (L5) | **Implementer**: Thor (L4) | **Contracts**: `contract-ledger.md` (`§2–§3`)

## 1. Vertical Slice Execution Table
| Slice | Scope & `REQ-ID`s | Allowed Files (`contract-ledger.md §2`) | BVA / BOLA / Concurrency Tests | Verify Command | Status |
| :-: | :--- | :--- | :--- | :--- | :-: |
| **F1** | `[Slice 1 — REQ-1]` | `[MOD] path` · `[NEW] path` | `[Happy, BVA min-1..max+1, 409/403]` | `.agents/scripts/verify-gates.sh --slice --design-dir docs/design/<slug>` | `[ ]` |
| **F2** | `[Slice 2 — REQ-2]` | `[MOD] path` · `[NEW] path` | `[Edge cases + Bruno bru.setVar]` | `.agents/scripts/verify-gates.sh --slice --design-dir docs/design/<slug>` | `[ ]` |

## 2. Phase 3b–3c Review & E2E Handoff
- **Review Packet (`3b`)**: `.agents/scripts/verify-gates.sh --prepare-review --base <base-sha> --design-dir docs/design/<slug>` -> parallel `Loki || Odin` (`<= 2` turns).
- **End-of-Flow (`3c`)**: `.agents/scripts/run-e2e-flow.sh --design-dir docs/design/<slug>` *(with `--skip-*` per `selected_flow`)* + `changelist.md` -> **`G2`**.

## 3. Gate G1 Sign-Off
- [ ] `gate_status: APPROVED` (with `hld.md`, `lld.md` & `contract-ledger.md` at `G1`) — Notes: `[...]`
