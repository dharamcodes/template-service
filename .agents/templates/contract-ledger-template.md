---
feature: <slug>
tier: S | M | L
gate: G1
gate_status: PENDING_BORR
approved_by: null
base_sha: <git-sha>
last_reviewed_sha: null
---
# Contract Ledger — `<slug>` (Canonical DRY Source of Truth, `<= 80L` Target)

> **Single-Owner Rule**: Own all wire/data/CLI contracts, approved patterns, slice file allowlists, and REQ traceability here (`DesignDocs` soft `WARN` > `85L`). `lld.md` and `development-plan.md` reference `§2–§3` instead of repeating tables.

## 1. Scope & Locked Decisions
- **Goals**: `[REQ-1..N]` | **Non-Goals (YAGNI)**: `[explicit exclusions]`
- **ADRs / Door Type**: `[Two-Way Door | adr-001 (One-Way Door): 1-line decision]`

## 2. Exact Contracts (Verified `path:line` or `[NEW]`)
- **Wire / CLI / Events**: `[METHOD /api/v1/<path> | flags | auth+BOLA | status | ErrorType.ENUM -> message.key]`
- **DTOs / Schemas / Bounds**: `[RecordName(field: Type [@NotBlank @Size(...)], norm: trim/UTC/Locale.ROOT, page 1..100)]`
- **Indexes (ESR) / State**: `[index_name: {k1:1, k2:1} unique=<bool> -> queryMethod() | N/A]`
- **Approved Patterns & Bounds**: `[Module -> Direct SOLID Service | PatternName (SOLID, concrete trigger today, anti-ceremony bounds)]`
- **Per-Slice File Allowlist**:
  - `F1`: `[MOD] path:line`, `[NEW] path`
  - `F2`: `[MOD] path:line`, `[NEW] path`

## 3. Traceability Matrix (Zero Orphan Rows)
| REQ | Slice | Code / Governance Symbol | Unit / BVA / IT Verification | Bruno `.bru` | Status |
| :--- | :-: | :--- | :--- | :--- | :-: |
| `REQ-1` | `F1` | `[Class.method / path:line]` | `[Test#case + BVA bounds]` | `[01-*.bru \| N/A]` | `[ ]` |

## 4. Open Items / Deviations
- `None`
