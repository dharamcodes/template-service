---
feature: <slug>
tier: M | L
gate: G2
gate_status: PENDING_BORR
approved_by: null
base_sha: <git-sha>
---
# LLD: [Feature / Module Name]

- **Owner**: Loki (L5) | **Parents**: `hld.md`, `adr-*.md` | **Date**: `[YYYY-MM-DD]`
- **Grounding**: Cite verified live symbols as `path:line`; mark new files/symbols `[NEW]`.

## 1. Module, Package & SOLID Topology
`[Real package paths only (YAGNI). Thin controllers, stateless constructor-injected services (Direct SOLID Service by default), strict compile-time mappers.]`
```mermaid
classDiagram
    class ResourceController { +create(Req) Res }
    class ResourceService { +create(Req) Res }
    ResourceController --> ResourceService
```

### 1.1 Design Pattern & SOLID Decisions
| Module / Seam | Chosen Pattern (or `Direct SOLID Service`) | SOLID Principle | Concrete Trigger / Seam | Why Not Simpler (YAGNI Check) |
| :--- | :--- | :--- | :--- | :--- |
| `[pkg.ClassName]` | `[Direct SOLID Service \| Pattern]` | `[SRP, OCP, DIP]` | `[Concrete today trigger or N/A]` | `[Why no extra interface/pattern or why needed today]` |

## 2. Schema & ESR Index Plan (Zero `COLLSCAN` / Zero `N+1`)
- **Entity / Store**: `[collection/table, ID generator, audit fields, immutable views]`
| Query Method | E -> S -> R Fields | Index Name | Unique |
| :--- | :--- | :--- | :-: |
| `[findBy...]` | `owner`(E), `name`(E) | `[uniq_owner_name]` | `true` |

## 3. API Contracts, Bounds & Verbatim Error Map
| Method | Path | Auth & BOLA | Request DTO | Success | Errors |
| :--- | :--- | :--- | :--- | :-: | :--- |
| `POST` | `/api/v1/[res]` | `[role+owner]` | `[Req]` | `201` | `400,401,403,409,500` |

- **Immutable DTOs & Normalization**: `[record fields, @NotBlank/@Size/@Min/@Max/@Pattern, trim/Locale.ROOT/UTC, paging 1..100]`
- **Verbatim Error Mapping**: `[400/401/403/404/409 -> exact ErrorType enum + message key]`

## 4. Concurrency, Cache, Observability & Flows
- **Concurrency/Idempotency**: `[stateless singletons, DB unique index -> 409 / CAS]` | **Cache**: `[maxSize+TTL or N/A]` | **Obs/Sec**: `[low-card metrics, CRLF-safe logs, BOLA helper]`
```mermaid
sequenceDiagram
    autonumber
    participant C as "Client"
    participant S as "Controller/Service"
    participant D as "Store"
    C->>S: "Validated DTO"
    S->>D: "IXSCAN / Atomic Write"
    D-->>S: "Entity"
    S-->>C: "Immutable DTO"
```

## 5. Gate G2 Sign-Off
- **Odin G2 Pattern & YAGNI Audit** *(Tier `M`/`L`)*: `[PASS | REVISE — pattern validity, HLD boundary fit & YAGNI findings]`
- [ ] `gate_status: APPROVED` (with `contract-ledger.md` & `development-plan.md`) — Notes: `[...]`
