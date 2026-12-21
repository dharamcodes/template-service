---
feature: workflow-manager
tier: L
gate: G2
gate_status: APPROVED
approved_by: human
base_sha: f78f764
---
# LLD: Workflow Manager CRUD & Lifecycle Service

- **Owner**: Loki (L5) | **Parents**: [hld.md](hld.md), [adr-001-time-window-state-derivation.md](adr-001-time-window-state-derivation.md), [adr-002-bounded-in-memory-caching.md](adr-002-bounded-in-memory-caching.md) | **Date**: `2026-12-21`
- **Confirmed G1 Decisions**:
  1. Enforce unique active workflow `name` per owner (`409 DATA_EXISTS` via partial unique index on `{ownerUsername: 1, normalizedName: 1}` where `isActive: true`).
  2. Early explicit `start` retains scheduled `midpoint = startTime + (endTime - startTime) / 2` (remains `FIRST_HALF` until `midpoint`).

## 1. Module, Package & SOLID Topology
Dedicated vertical domain package `com.example.app.workflow` (`[NEW]`, auto-scanned by `TemplateServiceApplication.java:7`), reusing platform config/security/exception/cache primitives with zero drive-by refactors:

- **Config (`[NEW]`/`[MOD]`)**:
  - `[NEW]` `com.example.app.common.config.TimeConfig`: exposes `@Bean Clock` (`Clock.systemUTC()`).
  - `[MOD]` `src/main/java/com/example/app/common/cache/CacheSpec.java:10`: adds `WORKFLOW_BY_ID("workflowById", 10_000L, Duration.ofSeconds(30), false)` wired by `CacheConfig.java:22`.
  - `[MOD]` `src/main/java/com/example/app/exception/constant/ErrorType.java:48`: adds `INVALID_STATE_TRANSITION(409, "E0041", "error.message.INVALID_STATE_TRANSITION")`.
  - `[MOD]` `src/main/resources/messages/message.yml:42`: adds `INVALID_STATE_TRANSITION: Invalid workflow state transition.`.
- **Workflow Domain (`[NEW]` under `src/main/java/com/example/app/workflow/`)**:
  - `domain/WorkflowState.java` (`SCHEDULED`, `STARTED`, `ENDED`), `domain/WorkflowSubstate.java` (`FIRST_HALF`, `SECOND_HALF`), `domain/WorkflowStateEvaluation.java` (record), `domain/WorkflowSnapshot.java` (immutable cached record), `domain/WorkflowStateEvaluator.java` (pure stateless `@Component`).
  - `model/entity/WorkflowEntity.java` (`@Document("workflows")`, `@Base32IdGen`, extends `BaseEntity` (`BaseEntity.java:11`)).
  - `model/request/CreateWorkflowRequest.java`, `model/request/UpdateWorkflowRequest.java` (immutable `record`s).
  - `model/response/WorkflowResponse.java`, `model/response/WorkflowPageResponse.java` (immutable `record`s).
  - `repository/WorkflowRepository.java` (extends `MongoRepository<WorkflowEntity, String>`).
  - `mapper/WorkflowMapper.java` (`@Mapper(config = DefaultMapperConfig.class)` referencing `DefaultMapperConfig.java:10`, `ReportingPolicy.ERROR`).
  - `service/WorkflowSnapshotStore.java` (Spring-proxied Caffeine cache boundary avoiding self-invocation bypass).
  - `service/WorkflowService.java` (narrow interface) & `service/impl/WorkflowServiceImpl.java` (stateless singleton, constructor injection).
  - `controller/WorkflowController.java` (`@RestController`, `@Validated`, `@RequestMapping("/api/v1/workflows")`, thin delegation).

```mermaid
classDiagram
    class WorkflowController {
        +create(CreateWorkflowRequest) ResponseEntity~WorkflowResponse~
        +get(String) ResponseEntity~WorkflowResponse~
        +list(int, int, WorkflowState) ResponseEntity~WorkflowPageResponse~
        +update(String, UpdateWorkflowRequest) ResponseEntity~WorkflowResponse~
        +delete(String) ResponseEntity~Void~
        +start(String) ResponseEntity~WorkflowResponse~
        +end(String) ResponseEntity~WorkflowResponse~
    }
    class WorkflowService {
        <<interface>>
    }
    class WorkflowServiceImpl {
        -WorkflowRepository repo
        -WorkflowSnapshotStore snapshotStore
        -WorkflowStateEvaluator evaluator
        -WorkflowMapper mapper
        -MongoTemplate mongoTemplate
        -Clock clock
        -MeterRegistry meterRegistry
    }
    class WorkflowSnapshotStore {
        +findActiveSnapshot(String) WorkflowSnapshot
        +evict(String) void
    }
    class WorkflowStateEvaluator {
        +computeMidpoint(Instant, Instant) Instant
        +evaluate(Instant, Instant, Instant, Instant, Instant) WorkflowStateEvaluation
    }
    WorkflowController --> WorkflowService
    WorkflowService <|.. WorkflowServiceImpl
    WorkflowServiceImpl --> WorkflowSnapshotStore
    WorkflowServiceImpl --> WorkflowStateEvaluator
    WorkflowServiceImpl --> WorkflowRepository
    WorkflowSnapshotStore --> WorkflowRepository
```

## 2. Schema & ESR Index Plan (Zero `COLLSCAN` / Zero `N+1`)
- **Entity (`[NEW] WorkflowEntity`)**:
  - Collection: `workflows` | ID Gen: `@Base32IdGen` (`Base32IdGen.java`) on `@Identifier String identifier` | Locking: `@Version Long version` | Audit: `BaseEntity` (`createdBy`, `createdAt`, `updatedBy`, `updatedAt` via `MongoAuditConfig.java:12`).
  - Fields: `@Id String id`, `@Version Long version`, `@Identifier String identifier`, `String ownerUsername`, `String name`, `String normalizedName`, `String description`, `Instant startTime`, `Instant endTime`, `Instant actualStartedAt`, `Instant actualEndedAt`, `Boolean isActive`.
- **Indexes (`[MOD] src/main/resources/config/index-config.yml:38`)**:

| Query / Constraint | E -> S -> R Fields | Index Name | Unique | Partial Filter |
| :--- | :--- | :--- | :-: | :--- |
| `findByIdentifierAndIsActiveTrue(id)` / `findByIdentifier(id)` | `identifier`(E) | `uniq_workflow_identifier` | `true` | — |
| Active owner name uniqueness (`DuplicateKeyException` -> `409`) | `ownerUsername`(E), `normalizedName`(E) | `uniq_workflow_owner_active_name` | `true` | `{ isActive: true }` |
| `list(owner, page, size)` (unfiltered) | `ownerUsername`(E), `isActive`(E), `createdAt`(S:-1) | `idx_workflow_owner_active_created_esr` | `false` | — |
| `list(owner, page, size, state)` (time-window range) | `ownerUsername`(E), `isActive`(E), `startTime`(R:1), `endTime`(R:1) | `idx_workflow_owner_active_window_esr` | `false` | — |

- **State-Filter Predicate Translation** (in `WorkflowServiceImpl` via `MongoTemplate`, always prefixed by `ownerUsername == caller` and `isActive == true`, sorted `createdAt DESC`, bounded by `PageRequest.of(page, size)`):
  - `SCHEDULED`: `actualStartedAt == null && actualEndedAt == null && startTime > now`
  - `STARTED`: `actualEndedAt == null && endTime > now && (actualStartedAt != null || startTime <= now)`
  - `ENDED`: `actualEndedAt != null || endTime <= now`

## 3. API Contracts, Bounds & Verbatim Error Map
Protected fail-closed by `AuthConfig.java:105-106` (`.anyRequest().hasAnyRole("APP_USER", "APP_MANAGER", "APP_ADMIN", "SUPER_USER")`).

| Method | Path | Auth & BOLA | Request DTO | Success | Errors |
| :--- | :--- | :--- | :--- | :-: | :--- |
| `POST` | `/api/v1/workflows` | Auth JWT; `ownerUsername` from JWT | `CreateWorkflowRequest` | `201` | `400,401,409,500` |
| `GET` | `/api/v1/workflows/{identifier}` | Auth JWT + `requireSelfOrAdmin(owner)` | — | `200` | `400,401,403,404,500` |
| `GET` | `/api/v1/workflows?page=0&size=20&state=` | Auth JWT; scoped to `caller` | Query params | `200` | `400,401,500` |
| `PUT` | `/api/v1/workflows/{identifier}` | Auth JWT + `requireSelfOrAdmin(owner)` | `UpdateWorkflowRequest` | `200` | `400,401,403,404,409,500` |
| `DELETE` | `/api/v1/workflows/{identifier}` | Auth JWT + `requireSelfOrAdmin(owner)` | — | `204` | `400,401,403,404,500` |
| `POST` | `/api/v1/workflows/{identifier}/start` | Auth JWT + `requireSelfOrAdmin(owner)` | — | `200` | `400,401,403,404,409,500` |
| `POST` | `/api/v1/workflows/{identifier}/end` | Auth JWT + `requireSelfOrAdmin(owner)` | — | `200` | `400,401,403,404,409,500` |

- **Immutable DTOs, Bounds & Normalization**:
  - `CreateWorkflowRequest` / `UpdateWorkflowRequest`: `@NotBlank @Size(max = 120) String name`, `@Size(max = 1000) String description`, `@NotNull Instant startTime`, `@NotNull Instant endTime`.
  - Normalization: `name = raw.trim()`, `normalizedName = name.toLowerCase(Locale.ROOT)`, `description = raw == null ? null : raw.trim()`, timestamps stored as UTC `Instant`.
  - Window invariant: `Duration.between(startTime, endTime).compareTo(Duration.ofSeconds(2)) >= 0` (else `400 VALIDATION_FAILED`).
  - `PUT` guard: reject if derived state is `ENDED` (`409 INVALID_STATE_TRANSITION`); reject if derived state is `STARTED` and `startTime` or `endTime` changed (`409 INVALID_STATE_TRANSITION`).
  - Pagination bounds: `@Min(0) int page` (default `0`), `@Min(1) @Max(100) int size` (default `20`), optional `WorkflowState state`.
  - `WorkflowResponse`: `(identifier, ownerUsername, name, description, startTime, endTime, midpoint, actualStartedAt, actualEndedAt, state, substate, isActive, createdAt, updatedAt)`.
  - `WorkflowPageResponse`: `(List<WorkflowResponse> items, int page, int size, long totalElements, int totalPages)` with defensive `List.copyOf(items)` (never `null`).
  - `WorkflowMapper`: `@Mapper(config = DefaultMapperConfig.class)` ignoring `id`, `version`, `identifier`, `ownerUsername`, `normalizedName`, `actualStartedAt`, `actualEndedAt`, `isActive`, and `BaseEntity` audit fields on request mapping/merge.
- **Verbatim Error Mapping** (via `ExceptionAdvice.java:55-143`):
  - `400`: `VALIDATION_FAILED` (`E0039`, `error.message.VALIDATION_FAILED` — bean/constraint/window validation), `INVALID_PARAMETER` (`E0001`, `error.message.INVALID_PARAMETER` — blank identifier or invalid `state` enum), `INVALID_JSON_FORMAT` (`E0016`, `error.message.INVALID_JSON_FORMAT`).
  - `401`: `INVALID_TOKEN` (`E0013`) / `INVALID_CREDENTIALS` (`E0009`).
  - `403`: `ACCESS_DENIED` (`E0005`, `error.message.ACCESS_DENIED` — `IdentityContextUtils.requireSelfOrAdmin`, `IdentityContextUtils.java:93`).
  - `404`: `DATA_NOT_FOUND` (`E0004`, `error.message.DATA_NOT_FOUND` — missing or soft-deleted workflow).
  - `409`: `DATA_EXISTS` (`E0006`, `error.message.DATA_EXISTS` — `DuplicateKeyException` on active name or `OptimisticLockingFailureException` on `@Version`, `ExceptionAdvice.java:70-74`); `[NEW] INVALID_STATE_TRANSITION` (`E0041`, `error.message.INVALID_STATE_TRANSITION` — invalid `start`/`end` or disallowed `PUT`).

## 4. Concurrency, Cache, Observability & Flows
- **Concurrency & Idempotency**: Stateless singletons; DB unique index `uniq_workflow_owner_active_name` enforces uniqueness with zero TOCTOU; `@Version` optimistic locking protects concurrent `PUT`/`start`/`end`/`DELETE` (`OptimisticLockingFailureException` -> `409 DATA_EXISTS`).
- **Cache (`ADR-002`)**: `CacheSpec.WORKFLOW_BY_ID` (`workflowById`, `maximumSize = 10_000`, `TTL = 30s`, `recordStats()`). `WorkflowSnapshotStore` caches immutable `WorkflowSnapshot` (persisted fields only, `unless = "#result == null"`). `requireSelfOrAdmin` and `WorkflowStateEvaluator.evaluate(..., clock.instant())` execute on every read. All mutations evict `identifier` post-write. List queries bypass cache.
- **Observability & Security**: Micrometer counter `workflow.transitions.total` with low-cardinality tags `action={start|end}`, `outcome={success|rejected}`. All log values sanitized via `IdentityContextUtils.sanitizeForLog` (`IdentityContextUtils.java:101`). OpenAPI spec registered in `springdoc-config.yml:13` (`workflow-api.json` + merged into `openapi.json`), disabled in prod (`application-prod.yml:28-32`).

```mermaid
sequenceDiagram
    autonumber
    participant C as "Client (JWT)"
    participant WC as "WorkflowController"
    participant WS as "WorkflowServiceImpl"
    participant SS as "WorkflowSnapshotStore (Caffeine)"
    participant DB as "MongoDB (workflows)"
    participant EV as "WorkflowStateEvaluator + Clock"

    C->>WC: "GET /api/v1/workflows/{id}"
    WC->>WS: "getWorkflow(id)"
    WS->>SS: "findActiveSnapshot(id)"
    alt "Cache Miss"
        SS->>DB: "IXSCAN uniq_workflow_identifier"
        DB-->>SS: "WorkflowEntity -> WorkflowSnapshot"
    end
    SS-->>WS: "WorkflowSnapshot"
    WS->>WS: "requireSelfOrAdmin(snapshot.ownerUsername)"
    WS->>EV: "evaluate(window, actuals, clock.instant())"
    EV-->>WS: "WorkflowStateEvaluation (state, substate, midpoint)"
    WS-->>C: "200 WorkflowResponse"
```

```mermaid
sequenceDiagram
    autonumber
    participant C as "Client (JWT)"
    participant WS as "WorkflowServiceImpl"
    participant EV as "WorkflowStateEvaluator + Clock"
    participant DB as "MongoDB (workflows)"
    participant SS as "WorkflowSnapshotStore"

    C->>WS: "POST /api/v1/workflows/{id}/start"
    WS->>DB: "findByIdentifierAndIsActiveTrue(id)"
    WS->>WS: "requireSelfOrAdmin(entity.ownerUsername)"
    WS->>EV: "evaluate(..., now)"
    alt "state != SCHEDULED"
        WS->>WS: "metric(start, rejected)"
        WS-->>C: "409 INVALID_STATE_TRANSITION"
    else "state == SCHEDULED"
        WS->>DB: "save(actualStartedAt = now, @Version)"
        WS->>SS: "evict(id)"
        WS->>WS: "metric(start, success)"
        WS->>EV: "evaluate(..., now) [scheduled midpoint retained]"
        WS-->>C: "200 WorkflowResponse (STARTED, FIRST_HALF|SECOND_HALF)"
    end
```

## 5. Gate G2 Sign-Off
- [ ] `gate_status: APPROVED` (with [contract-ledger.md](contract-ledger.md) & [development-plan.md](development-plan.md)) — Notes: `[...]`
