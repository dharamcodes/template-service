# Low-Level Design (LLD) — Implementation-Ready Specification

## [Feature / Module Name]

- **Author**: Loki (Senior Software Engineer III — L5)
- **Parent HLD & ADRs**: `[hld.md, adr-001-*.md]`
- **Status**: `[DRAFT — AWAITING HUMAN GATE 2 APPROVAL | APPROVED]`
- **Date**: `[YYYY-MM-DD]`

---

## 1. Module, Package & SOLID Component Topology
[Map exact real packages discovered via `project-context`. Mark new files `[NEW]` and modified files `[MODIFIED]`. Introduce new packages strictly when needed (YAGNI).]

```mermaid
classDiagram
    class ResourceController {
        +create(ResourceRequest) ResourceResponse
        +getById(String id) ResourceResponse
    }
    class ResourceService {
        <<interface>>
        +create(ResourceRequest) ResourceResponse
        +getById(String id) ResourceResponse
    }
    ResourceController --> ResourceService
```

---

## 2. Data Model, Schema & ESR Index Query Plan

### 2.1 Entity / Table Contract
- **Store / Collection / Table**: `[name]`
- **Identifier & Auditing**: `[Primary ID, business ID generator, audit fields]`
- **Fields & Defensive Immutability**: `[Exact types, nullability, unmodifiable collection views]`

### 2.2 ESR-Aligned Index Plan (Zero `COLLSCAN` / Zero `N+1`)
| Query / Repository Method | Equality -> Sort -> Range Fields | Index Name & Definition | Uniqueness |
| :--- | :--- | :--- | :--- |
| `[findByOwnerAndName]` | `owner` (E), `name` (E) | `[uniq_owner_name]` | `unique: true` |

---

## 3. Resource-Oriented API Contracts, Validation Bounds & Canonical Error Matrix

### 3.1 Endpoint Summary
| Method | Path | Auth Role & BOLA Rule | Request DTO | Success | Canonical Error Codes |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/[resources]` | `[Role + Owner Scope]` | `[RequestDTO]` | `201`/`200` | `400`, `401`, `403`, `409`, `500` |

### 3.2 Immutable DTO Signatures & Normalization Rules
[Exact `record`/DTO fields, validation bounds (`@NotBlank`, `@Size`, `@Min`, `@Max`, `@Pattern`), and canonical normalization (`trim`, `Locale.ROOT`, `ZoneOffset.UTC`).]

### 3.3 Verbatim Canonical Error Mapping
| Failure Scenario | HTTP Status | Canonical Error Enum / Code | Exact Message |
| :--- | :--- | :--- | :--- |
| Validation failure | `400` | `[Project validation code]` | `[Verbatim catalog message]` |
| Missing/invalid token | `401` | `[Project auth code]` | `[Verbatim catalog message]` |
| Insufficient role / BOLA | `403` | `[Project access-denied code]` | `[Verbatim catalog message]` |
| Target absent | `404` | `[Project not-found code]` | `[Verbatim catalog message]` |
| Unique constraint race | `409` | `[Project conflict code]` | `[Verbatim catalog message]` |

---

## 4. Concurrency, Caching, Observability & System Flows

### 4.1 Concurrency, Idempotency & Observability Proof
- **Stateless Concurrency**: `[Confirm zero mutable singleton state; unique-index / CAS race handling]`
- **Caching Strategy**: `[Bounded maximumSize, TTL, eviction triggers—or N/A]`
- **Observability & Security**: `[Low-cardinality metrics, CRLF-sanitized structured log fields, BOLA helper calls]`

### 4.2 Technical Sequence Flow
```mermaid
sequenceDiagram
    autonumber
    participant C as "Client"
    participant Ctrl as "Controller"
    participant Svc as "Service"
    participant DB as "Data Store"
    C->>Ctrl: "HTTP Request"
    Ctrl->>Svc: "Validated DTO"
    Svc->>DB: "Index-Backed Query / Atomic Write"
    DB-->>Svc: "Entity"
    Svc-->>Ctrl: "Immutable Response DTO"
    Ctrl-->>C: "HTTP Response"
```

### 4.3 Aggregate State & Retry/Idempotency Flow
```mermaid
stateDiagram-v2
    [*] --> ACTIVE: "Create"
    ACTIVE --> INACTIVE: "Deactivate / Delete"
    INACTIVE --> [*]
```

---

## 5. 🛑 Human Gate 2 — LLD Review & Approval
- [ ] **Human Review & Approval (LLD & Development Plan)**: `[PENDING | APPROVED]` — Reviewer Notes: `[...]`
