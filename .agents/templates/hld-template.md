---
feature: <slug>
tier: M | L
gate: G1
gate_status: PENDING_HUMAN
approved_by: null
base_sha: <git-sha>
---
# HLD: [Feature / System Name]

- **Owner**: Odin (L6+) | **Date**: `[YYYY-MM-DD]` | **ADRs**: `[adr-001-*.md]`
- **Working Backwards**: Problem -> Expected Outcome
- **Goals**: `[REQ-1..N]` | **Non-Goals (YAGNI)**: `[explicit exclusions]`
- **Assumptions / Open Questions**: `[numbered list for G1]`

## 1. Domain Model & Invariants
- **Bounded Contexts / Aggregates** (`path:line` or `[NEW]`): `[...]`
- **Invariants & Idempotency**: `[unique key/409, bounds, consistency model]`

## 2. Architecture & Flow
```mermaid
flowchart TD
    C["Client"] --> S["Service"] --> D[("Store")]
```

## 3. Capacity, Latency & SLOs *(Full math for Tier L; concise bounds for Tier M)*
- **Traffic / Storage / Index RAM**: `[QPS, 12-24 mo bytes]`
- **P99 Budget & Caps**: `[auth+val+DB+ser <= target; page 1..100; cache max+TTL; timeouts]`
- **SLIs / SLOs / 4 Golden Signals**: `[availability, P99, errors, saturation]`

## 4. STRIDE & FMEA Matrix
| Threat / Failure | Blast Radius | Signal | Mitigation / Recovery |
| :--- | :--- | :--- | :--- |
| `[S/T/R/I/D/E or dep failure]` | `[scope]` | `[metric/log]` | `[control/SOP]` |

## 5. Alternatives, Rollout & Rollback
- **Rejected Options**: `[A: why; B: why]`
- **Expand-Contract / Probes / Rollback**: `[additive compat, health/metrics, revert steps]`

## 6. Gate G1 Sign-Off
- [ ] `gate_status: APPROVED` — Reviewer notes: `[...]`
