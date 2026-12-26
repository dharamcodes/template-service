---
feature: <slug>
tier: M | L
gate: G1
gate_status: PENDING_BORR
approved_by: null
base_sha: <git-sha>
---
# HLD: [Feature / System Name]

> **DRY Line Budget**: Tier `M` lean target `<= 40L` (`DesignDocs` soft `WARN` > `45L`) · Tier `L` full target `<= 90L` (`WARN` > `95L`). Quote special-char Mermaid labels; zero raw HTML.

- **Owner**: Odin (L6+) | **Date**: `[YYYY-MM-DD]` | **ADRs**: `[adr-001-*.md | None (Two-Way Door)]`
- **Working Backwards**: `[Problem -> Measurable Outcome]`
- **Goals**: `[REQ-1..N]` | **Non-Goals (YAGNI)**: `[explicit exclusions]`

## 1. Architecture, Domain Boundaries & Invariants
- **Modules / Aggregates** (`path:line` or `[NEW]`): `[...]`
- **Invariants & Consistency**: `[idempotency/409, bounds, state transitions]`
```mermaid
flowchart LR
    C["Client"] --> S["Service"] --> D[("Store")]
```

## 2. Capacity, Latency & SLOs *(Concise bounds on Tier M; full math on Tier L)*
- **Traffic & Growth**: `[avg/peak QPS, 12-24 mo storage & index RAM]`
- **Latency & Resource Caps**: `[P95/P99 budget; page 1..100; cache max+TTL; timeouts/retries]`
- **SLIs / 4 Golden Signals**: `[availability, latency, error rate, saturation]`

## 3. STRIDE, FMEA & Rollback
| Threat / Dependency Failure | Blast Radius | Signal | Mitigation / Rollback |
| :--- | :--- | :--- | :--- |
| `[S/T/R/I/D/E or dep outage]` | `[scope]` | `[metric/log]` | `[control, expand-contract / revert SOP]` |

## 4. Gate G1 Sign-Off *(0-Stop Handoff Into Loki LLD -> Unified Borr G1 Approval)*
- [ ] `gate_status: APPROVED` (with `lld.md`, `contract-ledger.md` & `development-plan.md` at `G1`) — Notes: `[...]`
