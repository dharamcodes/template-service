---
feature: <slug>
tier: S | M | L
gate: G2
gate_status: PENDING_BORR
approved_by: null
base_sha: <git-sha>
last_reviewed_sha: null
---
# Contract Ledger — `<slug>` (Compact Handoff, <= 120 Lines)

## 1. Scope & Locked Decisions
- **Goals**: `[REQ-1: ...]`
- **Non-Goals (YAGNI)**: `[...]`
- **ADRs**: `adr-001` (`One-Way|Two-Way`): `[1-line decision]`

## 2. Exact Contracts (Verified `path:line` or `[NEW]`)
- **Endpoints**: `METHOD /api/v1/<path>` | Auth/BOLA: `[role+owner]` | Status: `201/200` | Errors: `[EXACT_ENUM]`
- **DTOs & Bounds**: `RecordName(field: Type [@NotBlank @Size(...)], norm: trim/UTC/Locale.ROOT)`
- **Errors**: `HTTP -> ErrorType.ENUM -> message.key (verbatim)`
- **Indexes (ESR)**: `index_name: {k1:1, k2:1} unique=<bool> -> queryMethod()`
- **Approved Patterns & Bounds**: `[Module -> Direct SOLID Service | PatternName (SOLID, concrete trigger, anti-sloppiness bounds)]`
- **Packages/Files**: `[MOD] path:line` | `[NEW] path`

## 3. Traceability Matrix (Zero Orphan Rows)
| REQ | Slice | Code Symbol | Unit/IT Test | Bruno `.bru` | Status |
| :--- | :-: | :--- | :--- | :--- | :-: |
| `REQ-1` | `F1` | `[Class.method]` | `[Test#case]` | `[01-*.bru]` | `[ ]` |

## 4. Open Items / Deviations
- `[None]`
