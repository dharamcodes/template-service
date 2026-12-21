---
feature: workflow-manager
tier: L
gate: G1
gate_status: APPROVED
approved_by: human
base_sha: f78f764
---
# HLD: Workflow Manager CRUD & Lifecycle Service

- **Owner**: Odin (L6+) | **Date**: `2026-12-21` | **ADRs**: [adr-001-time-window-state-derivation.md](adr-001-time-window-state-derivation.md), [adr-002-bounded-in-memory-caching.md](adr-002-bounded-in-memory-caching.md)
- **Working Backwards**: Authenticated users need CRUD APIs to create and manage time-bounded workflows whose lifecycle (`SCHEDULED` -> `STARTED[FIRST_HALF | SECOND_HALF]` -> `ENDED`) advances accurately at time boundaries and supports explicit start/end overrides without background polling jobs, Redis infrastructure, or breaking existing auth contracts.
- **Goals**: `REQ-1` (owner-scoped CRUD endpoints for workflows), `REQ-2` (deterministic state `SCHEDULED|STARTED|ENDED` and `STARTED` substate `FIRST_HALF|SECOND_HALF` across `midpoint = startTime + (endTime - startTime) / 2`, driven by injectable `Clock` plus explicit start/end transitions), MongoDB persistence with ESR indexes, bounded Caffeine caching, `>= 95%` test coverage, zero breaking changes to `LoginResponse` (`src/main/java/com/example/app/security/model/response/LoginResponse.java`).
- **Non-Goals (YAGNI)**: Distributed Redis cache; background scheduler/cron state-transition workers; event bus/webhooks on state transitions; cross-user workflow sharing or RBAC delegation beyond existing owner-or-admin (`IdentityContextUtils.java:93`).
- **Assumptions / Open Questions for G1**:
  1. **Active Name Uniqueness**: Active workflow names are unique per `ownerUsername` (case-insensitive `normalizedName` partial unique index -> `409 DATA_EXISTS`), matching `accounts` (`index-config.yml:12-19`). Confirm if duplicate active names per owner should instead be allowed.
  2. **Explicit Start Early Midpoint**: If a workflow is explicitly started before `startTime`, `midpoint` remains `startTime + (endTime - startTime) / 2` (so it stays in `FIRST_HALF` until `midpoint`), matching the G0 formula. Confirm if `midpoint` should instead recalculate from `actualStartedAt`.
  3. **Immutability After `ENDED`**: `PUT` updates are rejected once a workflow reaches `ENDED` (`409` invalid state transition); `startTime`/`endTime` edits are allowed only while `SCHEDULED`.

## 1. Domain Model & Invariants
- **Bounded Contexts / Aggregates**:
  - `[NEW] WorkflowEntity` (`@Document(collection = "workflows")`, `@Base32IdGen`, extends `BaseEntity` (`src/main/java/com/example/app/common/model/entity/BaseEntity.java:11`)): `@Id String id`, `@Version Long version`, `@Identifier String identifier` (Base32), `String ownerUsername`, `String name`, `String normalizedName`, `String description`, `Instant startTime`, `Instant endTime`, `Instant actualStartedAt`, `Instant actualEndedAt`, `Boolean isActive`.
  - `[NEW] WorkflowState` (`SCHEDULED`, `STARTED`, `ENDED`) and `[NEW] WorkflowSubstate` (`FIRST_HALF`, `SECOND_HALF`).
  - `[NEW] WorkflowStateEvaluator`: pure stateless domain service taking `(WorkflowSnapshot, Instant now)` and returning `(WorkflowState, WorkflowSubstate, Instant midpoint)`.
  - `[NEW] TimeConfig`: exposes `@Bean Clock` (`Clock.systemUTC()`) for deterministic test injection.
  - Reused platform symbols: `AuthConfig` (`src/main/java/com/example/app/security/config/AuthConfig.java:38`), `IdentityContextUtils` (`src/main/java/com/example/app/security/helper/IdentityContextUtils.java:17`), `CacheConfig` (`src/main/java/com/example/app/common/config/CacheConfig.java:17`), `CacheSpec` (`src/main/java/com/example/app/common/cache/CacheSpec.java:10`), `MongoAuditConfig` (`src/main/java/com/example/app/common/config/MongoAuditConfig.java:12`), `ExceptionAdvice` (`src/main/java/com/example/app/exception/ExceptionAdvice.java:33`), `ErrorType` (`src/main/java/com/example/app/exception/constant/ErrorType.java:8`).
- **Invariants & Idempotency**:
  - **Window Validity**: `startTime` and `endTime` are required UTC `Instant`s with `Duration.between(startTime, endTime) >= 2s` (guarantees `startTime < midpoint < endTime` where `midpoint = startTime.plus(Duration.between(startTime, endTime).dividedBy(2))`).
  - **State Derivation Rules** (evaluated at `now = clock.instant()`):
    - `ENDED` (`substate = null`) if `actualEndedAt != null || !now.isBefore(endTime)`.
    - `STARTED` if `actualStartedAt != null || !now.isBefore(startTime)`; `substate = now.isBefore(midpoint) ? FIRST_HALF : SECOND_HALF`.
    - `SCHEDULED` (`substate = null`) otherwise (`now < startTime && actualStartedAt == null && actualEndedAt == null`).
  - **Explicit Transitions**: `start` valid only when derived state is `SCHEDULED` (sets `actualStartedAt = now`); `end` valid only when derived state is `SCHEDULED` or `STARTED` (sets `actualEndedAt = now`). Invalid transitions fail closed with `[NEW] ErrorType.INVALID_STATE_TRANSITION` (`409`).
  - **Concurrency & Idempotency**: Optimistic locking via `@Version` (`OptimisticLockingFailureException` -> `409 DATA_EXISTS` in `ExceptionAdvice.java:70-74`); uniqueness enforced by MongoDB unique indexes (`DuplicateKeyException` -> `409 DATA_EXISTS`, zero TOCTOU).
  - **ESR Index Strategy** (`src/main/resources/config/index-config.yml`):
    - `uniq_workflow_identifier`: unique `{ identifier: 1 }` (point lookup).
    - `uniq_workflow_owner_active_name`: unique `{ ownerUsername: 1, normalizedName: 1 }` with `partialFilter: { isActive: true }`.
    - `idx_workflow_owner_active_created_esr`: `{ ownerUsername: 1, isActive: 1, createdAt: -1 }` (Equality -> Sort for paginated list).
    - `idx_workflow_owner_active_window_esr`: `{ ownerUsername: 1, isActive: 1, startTime: 1, endTime: 1 }` (Equality -> Range for state-filtered list).

## 2. Architecture & Flow
```mermaid
flowchart TD
    C["Client (JWT Bearer)"] --> F["AuthRateLimitFilter + JWTAuthFilter"]
    F --> WC["WorkflowController [NEW] (/api/v1/workflows)"]
    WC --> WS["WorkflowService [NEW]"]
    WS --> CC["Caffeine Cache (workflowById: 10k, 30s TTL)"]
    WS --> WR["WorkflowRepository [NEW]"]
    WR --> DB[("MongoDB (workflows)")]
    WS --> EV["WorkflowStateEvaluator [NEW] + Clock"]
    CC -. "Immutable Snapshot Only" .-> EV
```
- **API Surface** (`/api/v1/workflows`, protected by existing `AuthConfig.java:105-106` `.anyRequest().hasAnyRole(...)`):
  - `POST /api/v1/workflows` -> Create (`201 Created`).
  - `GET /api/v1/workflows/{identifier}` -> Read by ID (cache-aside snapshot + real-time state derivation).
  - `GET /api/v1/workflows?page=0&size=20&state=...` -> Paginated owner list (MongoDB ESR query, bypasses cache; `page >= 0`, `1 <= size <= 100`).
  - `PUT /api/v1/workflows/{identifier}` -> Update metadata/window + cache evict.
  - `DELETE /api/v1/workflows/{identifier}` -> Soft-delete (`isActive = false`) + cache evict.
  - `POST /api/v1/workflows/{identifier}/start` & `POST /api/v1/workflows/{identifier}/end` -> Explicit lifecycle transitions + cache evict.

## 3. Capacity, Latency & SLOs *(Full Tier L Sizing)*
- **Traffic / Storage / Index RAM**:
  - **Traffic**: Avg `50 QPS` (40 reads, 10 writes); Peak `250 QPS` (200 reads, 50 writes; 5x burst).
  - **Storage (12–24 mo)**: ~1.0 KB avg BSON document + ~350 B index entries (4 indexes). At 50,000 workflows/month -> `600k` docs / `~810 MB` at 12 mo; `1.2M` docs / `~1.62 GB` at 24 mo.
  - **Index RAM**: Working-set indexes `~210 MB` (12 mo) to `~420 MB` (24 mo) — fits within standard WiredTiger cache.
  - **JVM Cache RAM**: `10,000` immutable `WorkflowSnapshot` entries × `~600 B` = `~6 MB` heap per instance (`< 1.5%` of 512 MB heap).
- **P99 Latency Budget & Caps**:
  - **GET by ID (cache hit)**: Auth/JWT (`3 ms`) + Ownership & `Clock` eval (`1 ms`) + JSON ser (`2 ms`) = **`<= 15 ms` P99** (SLO `<= 50 ms`).
  - **GET by ID (miss) / List**: Auth (`3 ms`) + MongoDB ESR query (`15 ms`) + Eval/Ser (`3 ms`) = **`<= 40 ms` P99** (SLO `<= 100 ms`).
  - **Writes (`POST`/`PUT`/`DELETE`/transitions)**: Auth (`3 ms`) + Validation (`2 ms`) + MongoDB write (`25 ms`) + Cache evict (`1 ms`) = **`<= 60 ms` P99** (SLO `<= 200 ms`).
  - **Hard Caps**: Pagination `page >= 0`, `1 <= size <= 100`; `name <= 120` chars, `description <= 1000` chars; `CacheSpec.WORKFLOW_BY_ID` bounded at `maximumSize = 10_000`, `expireAfterWrite = 30s`; HTTP payload cap `1 MB` (`application.yml:6-7`).
- **SLIs / SLOs / 4 Golden Signals**:
  - **Availability**: `>= 99.9%` non-5xx responses (`http.server.requests` Prometheus histogram already configured in `application.yml:92-95`).
  - **Latency**: P99 `<= 100 ms` reads, `<= 200 ms` writes (aligned to `50ms,100ms,200ms,500ms,1s` SLO buckets).
  - **Errors**: 5xx rate `< 0.1%`; monitor 409 conflict spikes (`DATA_EXISTS` / `INVALID_STATE_TRANSITION`).
  - **Saturation**: Caffeine hit ratio & eviction rate (`CacheConfig.java:28` `recordStats()`), JVM heap `< 75%`, MongoDB connection pool utilization `< 70%`.
  - **Custom Metric**: Low-cardinality counter `workflow.transitions.total{action,outcome}` (no user/workflow IDs in tags).

## 4. STRIDE & FMEA Matrix
| Threat / Failure | Blast Radius | Signal | Mitigation / Recovery |
| :--- | :--- | :--- | :--- |
| **S**poofing: Forged/expired JWT on `/api/v1/workflows/**` | Unauthorized access | `401 INVALID_TOKEN` spike | Fail-closed `AuthConfig.java:105-106` + `JWTAuthFilter` + `AuthRateLimitFilter`. |
| **T**ampering: Client modifies `ownerUsername`, `state`, or ended workflow | Domain integrity | `400 VALIDATION_FAILED` / `409` | Ignore client-supplied `ownerUsername`/state via immutable request records + MapStruct `ReportingPolicy.ERROR`; reject `PUT` when `ENDED`. |
| **R**epudiation: Disputed start/end/delete actions | Audit gap | Missing actor in logs | `MongoAuditConfig.java:17` persists `createdBy`/`updatedBy`; structured logs sanitize inputs via `IdentityContextUtils.sanitizeForLog` (`IdentityContextUtils.java:101`). |
| **I**nfo Disclosure / **E**levation (BOLA): Accessing another user's workflow | Cross-tenant leak | `403 ACCESS_DENIED` logs | Enforce `IdentityContextUtils.requireSelfOrAdmin(ownerUsername)` (`IdentityContextUtils.java:93`) on every read/write/transition; list always filters by `ownerUsername`; prod Swagger disabled (`application-prod.yml:28-32`). |
| **D**oS: Unbounded pagination, huge payloads, cache thrashing | OOM / DB CPU spike | Heap/GC & latency alerts | Clamp `size <= 100`; bounded Caffeine (`10k`, `30s`); `1 MB` payload cap; ESR indexes prevent collection scans. |
| **FMEA**: MongoDB unavailable / high latency | All writes & cache misses fail | `500`/`503` spike, `/actuator/health` DOWN | Fail-fast driver timeouts; readiness probe removes unhealthy pod; cached reads continue serving until 30s TTL; SOP: restore MongoDB replica set. |
| **FMEA**: Multi-instance stale cache after mutation | Cross-pod read sees old metadata <= 30s | Stale read report | Time-window transitions are unaffected (computed live from `Clock`); metadata/explicit transitions converge within 30s TTL; upgrade path to Redis (ADR-002). |
| **FMEA**: Index drift on deploy (`fail-on-drift: true`) | Pod fails startup | Startup error in `MongoIndexInitializer` | Additive indexes in `index-config.yml` verified in Testcontainers CI before prod deploy; rollback removes new app version without dropping data. |

## 5. Alternatives, Rollout & Rollback
- **Rejected Options**:
  - *Persisted state + `@Scheduled` background poller* (Rejected in ADR-001: polling lag, distributed lock complexity, write amplification).
  - *Caching pre-computed `WorkflowResponse` DTOs* (Rejected in ADR-002: stale `state`/`substate` across time boundaries).
  - *Redis distributed cache* (Rejected per G0 Non-Goal: extra infra dependency not justified at current QPS).
- **Expand-Contract / Probes / Rollback**:
  - **Additive Expand-Only**: New `workflows` collection, new `/api/v1/workflows` routes, new `CacheSpec.WORKFLOW_BY_ID`, new OpenAPI spec `[NEW] workflow-api.json` registered in `springdoc-config.yml`. Zero breaking changes to `accounts`, `identities`, or `LoginResponse`.
  - **Probes & Graceful Shutdown**: Reuses `/actuator/health/liveness` & `/actuator/health/readiness` (`application.yml:85-86`) and `server.shutdown: graceful` (`30s`, `application.yml:3,17`).
  - **Rollback**: Redeploy previous image (`f78f764`). Existing auth/account flows are untouched; `workflows` collection remains safely dormant in MongoDB.

## 6. Gate G1 Sign-Off
- [ ] `gate_status: APPROVED` — Reviewer notes: `[...]`
