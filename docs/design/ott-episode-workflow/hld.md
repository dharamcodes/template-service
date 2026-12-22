---
feature: ott-episode-workflow
tier: M
gate: G1
gate_status: APPROVED
approved_by: null
base_sha: b3a94d1
---
# HLD: OTT Serial Episode Scheduling Workflow Manager

- **Owner**: Odin (L6+) | **Date**: `2026-12-22` | **ADRs**: [adr-001-atomic-state-transitions.md](adr-001-atomic-state-transitions.md)
- **Working Backwards**: OTT operations teams need a CRUD-first API to register and schedule serial episodes up to `SCHEDULED`, after which a Java 27 virtual-thread time observer automatically executes `SCHEDULED -> PLAYING -> COMPLETED` against server time with lock-free MongoDB atomicity, queryable by `episodeId` and verified by a colored real-time CLI E2E harness.
- **Goals**: `REQ-1` (MongoDB-backed, JWT-protected CRUD API with no separate transition endpoint), `REQ-2` (strict 5-state machine: CRUD-driven `CREATED -> WAITING -> SCHEDULED`, virtual-thread auto-driven `SCHEDULED -> PLAYING -> COMPLETED`, plus `GET /{episodeId}/state`), `REQ-3` (colored CLI E2E script with pass/fail counts, latencies, and real-time transition coverage).
- **Non-Goals (YAGNI)**: Dedicated state-transition API endpoint; auth brute-force rate limiting; Redis/Quartz/distributed locking; event streaming/webhooks; multi-tenant org hierarchy.
- **Assumptions / Open Questions**:
  1. **BOLA / Access Scope**: Default enforces `owner (createdBy) || role >= APP_MANAGER` on CRUD & state-lookup endpoints (reusing `RoleType.java:9-24` and `BaseEntity.java:13`). System virtual-thread observer executes with audit actor `system:workflow-observer`.
  2. **CRUD Progression Rules**: `POST /api/v1/episodes` always starts in `CREATED`. `PUT /api/v1/episodes/{episodeId}` advances `CREATED -> WAITING` on metadata update (without full schedule) and advances `CREATED`/`WAITING` -> `SCHEDULED` when both `scheduledAt` and `durationSeconds` (`>= 1`) are provided/confirmed. While `SCHEDULED`, `PUT` allows rescheduling/metadata edits; once `PLAYING` or `COMPLETED`, `PUT` returns `409 INVALID_STATE_TRANSITION`.
  3. **Time & Precision**: `scheduledAt` and computed `endsAt = scheduledAt + durationSeconds` are stored in UTC (`Instant`). Default observer poll interval is `250ms` (configurable via `app.workflow.observer.poll-interval-millis`), supporting 2–3s E2E playback tests cleanly.

## 1. Domain Model & Invariants
- **Bounded Contexts / Aggregates**:
  - **Existing Reused Components**: `BaseEntity` (`src/main/java/com/example/app/common/model/entity/BaseEntity.java:11-20`), `AuthConfig` (`src/main/java/com/example/app/security/config/AuthConfig.java:56-112`), `JWTAuthFilter` (`src/main/java/com/example/app/security/filter/JWTAuthFilter.java`), `IdentityContextUtils` (`src/main/java/com/example/app/security/helper/IdentityContextUtils.java`), `RoleType` (`src/main/java/com/example/app/security/constant/RoleType.java:9-35`), `ExceptionAdvice` (`src/main/java/com/example/app/exception/ExceptionAdvice.java:33-158`), `ErrorType` (`src/main/java/com/example/app/exception/constant/ErrorType.java:8-54`), `MongoIndexInitializer` (`src/main/java/com/example/app/common/mongo/MongoIndexInitializer.java:37-69`), `MapperType` (`src/main/java/com/example/app/common/mapper/MapperType.java:3-6`), Java 27 toolchain (`build.gradle:15`).
  - **New Domain Aggregate (`[NEW]`)**: `EpisodeWorkflowEntity` (`@Document(collection = "episode_workflows")`, extends `BaseEntity`, `@Version Long version`) under `com.example.app.workflow.model.entity`, with `EpisodeWorkflowState` enum (`CREATED`, `WAITING`, `SCHEDULED`, `PLAYING`, `COMPLETED`), `scheduledAt` (`Instant`), `durationSeconds` (`Long`), precomputed `endsAt` (`Instant`), `stateUpdatedAt` (`Instant`), and bounded `List<StateTransitionRecord>` (`<= 5` entries).
  - **New Application & Runtime Layer (`[NEW]`)**: `EpisodeWorkflowController` (`/api/v1/episodes`), `EpisodeWorkflowService` / `EpisodeWorkflowServiceImpl`, `EpisodeWorkflowServiceMapper` (`MapperType.EPISODE_WORKFLOW_MAPPER`), `EpisodeWorkflowRepository`, `EpisodeWorkflowSchedulerObserver` (Java 27 virtual-thread `SmartLifecycle` observer + injectable `Clock`), `WorkflowObserverProps`, and CLI E2E script `scripts/e2e-episode-workflow.sh`.
- **Invariants & Idempotency**:
  - **Unique `episodeId`**: Enforced via MongoDB unique index `uniq_episode_workflow_episode_id` in `src/main/resources/config/index-config.yml`; duplicate inserts map `DuplicateKeyException` -> `409 Conflict` (`ErrorType.DATA_EXISTS`, `ExceptionAdvice.java:70-74`).
  - **Strict Linear State Machine**: `CREATED -> WAITING -> SCHEDULED -> PLAYING -> COMPLETED`. Direct `CREATED -> SCHEDULED` via `PUT` records both `CREATED -> WAITING` and `WAITING -> SCHEDULED` audit steps to preserve full transition lineage. Invalid mutations (e.g., `PUT` on `PLAYING`/`COMPLETED`) return `409 Conflict` via additive `ErrorType.INVALID_STATE_TRANSITION` (`E0041`) in `ErrorType.java` + `src/main/resources/messages/message.yml`.
  - **Race-Free Atomic Transitions**: Both CRUD progression and virtual-thread auto-execution use `MongoTemplate.findAndModify` with state/time predicates (`adr-001-atomic-state-transitions.md`), eliminating TOCTOU races across concurrent HTTP updates, deletes, observer ticks, and app restarts.
  - **Input Bounds & Mass-Assignment Protection**: `episodeId` (`1..128`, `[A-Za-z0-9._:-]+`), `seriesId` (`1..128`), `title` (`1..200`), `seasonNumber` (`1..1000`), `episodeNumber` (`1..10000`), `durationSeconds` (`1..86400`), `scheduledAt` (UTC `Instant`); pagination clamped `page >= 0`, `1 <= size <= 100`. Request DTOs exclude `state`, `endsAt`, `transitionHistory`, `version`, and audit fields (ignored by MapStruct `ReportingPolicy.ERROR`).

## 2. Architecture & Flow
```mermaid
flowchart TD
    C["Client / CLI E2E Script"] --> F["JWTAuthFilter (AuthConfig.java:105)"]
    F --> CTL["EpisodeWorkflowController (/api/v1/episodes) [NEW]"]
    CTL --> SVC["EpisodeWorkflowServiceImpl [NEW]"]
    SVC --> REPO["EpisodeWorkflowRepository + MongoTemplate [NEW]"]
    OBS["EpisodeWorkflowSchedulerObserver (Java 27 Virtual Threads + Clock) [NEW]"] --> REPO
    REPO --> DB[("MongoDB: episode_workflows [NEW]")]
    SVC --> EXC["ExceptionAdvice (400/403/404/409) (ExceptionAdvice.java:33)"]
```

```mermaid
stateDiagram-v2
    [*] --> CREATED: POST /api/v1/episodes
    CREATED --> WAITING: PUT /episodes/{id} (metadata)
    WAITING --> SCHEDULED: PUT /episodes/{id} (scheduledAt + durationSeconds)
    CREATED --> SCHEDULED: PUT /episodes/{id} (scheduledAt + durationSeconds)
    SCHEDULED --> PLAYING: Virtual Thread Observer (now >= scheduledAt)
    PLAYING --> COMPLETED: Virtual Thread Observer (now >= endsAt)
    COMPLETED --> [*]
```

- **API Surface (`/api/v1/episodes`, uses existing CORS methods `GET/POST/PUT/DELETE` in `AuthConfig.java:119`; no transition endpoint)**:
  - `POST /api/v1/episodes` (`201`) — Create workflow in `CREATED`.
  - `GET /api/v1/episodes/{episodeId}` (`200`) — Get full workflow & transition history.
  - `GET /api/v1/episodes/{episodeId}/state` (`200`) — Lightweight current-state lookup (`episodeId`, `state`, `scheduledAt`, `durationSeconds`, `endsAt`, `stateUpdatedAt`).
  - `GET /api/v1/episodes?seriesId=&state=&page=0&size=20` (`200`) — Filtered, paginated list.
  - `PUT /api/v1/episodes/{episodeId}` (`200`) — Update metadata / advance `CREATED -> WAITING` or `CREATED|WAITING -> SCHEDULED` (or reschedule while `SCHEDULED`; rejected in `PLAYING`/`COMPLETED`).
  - `DELETE /api/v1/episodes/{episodeId}` (`204`) — Delete workflow (atomic observer predicates safely ignore deleted docs).
- **Virtual-Thread Observer Lifecycle**:
  - `SmartLifecycle` starts a daemon virtual thread (`Thread.ofVirtual().name("episode-workflow-observer")`) that ticks every `pollIntervalMillis` (default `250ms`, also wakeable on `PUT` to `SCHEDULED`) and invokes deterministic `processDueTransitions()`.
  - `processDueTransitions()` queries bounded batches (`batchSize`, default `100`) of due `SCHEDULED` (`scheduledAt <= clock.instant()`) and due `PLAYING` (`endsAt <= clock.instant()`) docs and executes atomic `findAndModify` updates on virtual threads (`Executors.newVirtualThreadPerTaskExecutor()`).
  - **Startup Recovery**: First tick after startup automatically catches up persisted `SCHEDULED`/`PLAYING` episodes (if `now >= endsAt`, executes `SCHEDULED -> PLAYING` then `PLAYING -> COMPLETED` in order).
  - **Hermetic Testing**: `app.workflow.observer.enabled=false` in unit tests + injected `Clock` lets tests invoke `processDueTransitions()` directly with zero `Thread.sleep`.

## 3. Capacity, Latency & SLOs *(Tier M Concise Bounds)*
- **Traffic / Storage / Index RAM**: Target 50 avg / 250 peak RPS; observer scans `<= 100` due docs/tick. ~1.3 KB/doc. At 500k episodes over 24 mo: ~650 MB data (~220 MB compressed) + ~120 MB index RAM across 4 ESR-aligned indexes in `index-config.yml`:
  1. `uniq_episode_workflow_episode_id`: `{ episodeId: 1 }` (unique)
  2. `idx_episode_workflow_series_state_sched`: `{ seriesId: 1, state: 1, scheduledAt: 1 }` (API listing)
  3. `idx_episode_workflow_state_sched`: `{ state: 1, scheduledAt: 1 }` (observer due `SCHEDULED`)
  4. `idx_episode_workflow_state_ends`: `{ state: 1, endsAt: 1 }` (observer due `PLAYING`)
- **P99 Budget & Caps**: API `<= 150 ms` P99 (JWT `<= 5 ms`, validation `<= 5 ms`, indexed MongoDB `<= 50 ms`, ser/net `<= 20 ms`, headroom `70 ms`). Observer transition lag `<= pollIntervalMillis + 100 ms` (`<= 350 ms` at default `250ms` tick). Pagination clamped `1..100`; Tomcat body cap 1 MB (`application.yml:6-7`).
- **SLIs / SLOs / 4 Golden Signals**: Availability `>= 99.9%`, API P99 `< 150 ms`, 5xx `< 0.1%`, observer tick error rate `< 0.1%`, MongoDB pool saturation `< 75%`. Metrics via existing Micrometer/Prometheus (`application.yml:87-95`) with low-cardinality tags (never `episodeId`).

## 4. STRIDE & FMEA Matrix
| Threat / Failure | Blast Radius | Signal | Mitigation / Recovery |
| :--- | :--- | :--- | :--- |
| **Spoofing**: Missing/forged/revoked JWT | Unauthorized workflow access | `401` metric, auth logs | Existing `JWTAuthFilter` + `AuthConfig.java:105-106` fail-closed (`APP_USER+`). |
| **Tampering / Mass Assignment**: Client injects `state=PLAYING` or `endsAt` | Bypassed schedule/state machine | Validation/audit logs | Request DTOs exclude `state`/`endsAt`; server computes `endsAt = scheduledAt + durationSeconds`. |
| **Repudiation / Log Injection**: CRLF in `episodeId`/`title` | Forged log entries | Warn logs | `IdentityContextUtils.sanitizeForLog` (`ExceptionAdvice.java:41`); audit `createdBy`/`updatedBy` + per-transition actor (`caller` or `system:workflow-observer`). |
| **Info Disclosure / Elevation (BOLA)**: `APP_USER` alters another user's episode | Cross-user tampering | `403 ACCESS_DENIED` | Service-layer guard: `createdBy.equals(caller) || callerRole.isAtLeast(RoleType.APP_MANAGER)`. |
| **DoS**: Unbounded list or observer storm | DB/CPU saturation | Latency/queue spike | Clamp API `size <= 100`, observer `batchSize <= 100`, `@Size` bounds, ESR indexes preventing collection scans. |
| **Race Condition**: Concurrent `PUT` reschedule / `DELETE` vs. observer tick | Invalid transition or ghost play | `0` modified / `409` | Atomic `findAndModify` with predicate `{episodeId, state, scheduledAt/endsAt <= now}` (`adr-001`). |
| **App Restart / Observer Exception** | Delayed playback transition | Observer error log/counter | Tick catches & logs per-episode exceptions (never kills observer loop); startup tick auto-recovers persisted `SCHEDULED`/`PLAYING` docs; `SmartLifecycle` graceful stop within 30s (`application.yml:17`). |

## 5. Alternatives, Rollout & Rollback
- **Rejected Options**:
  - *Dedicated `POST /transitions` endpoint*: Rejected per Borr `G1` direction (CRUD up to `SCHEDULED`, time-driven auto-execution thereafter).
  - *Per-episode sleeping virtual thread (`Thread.sleep` until `scheduledAt`)*: Rejected (loses state on restart, complex cancel/reschedule registry, leaks threads at 100k+ future schedules).
  - *Redis / Quartz distributed scheduler*: Rejected (explicit Non-Goal; DB-backed atomic `findAndModify` is lock-free and zero-dependency).
- **Expand-Contract / Probes / Rollback**:
  - **Expand-Contract**: Strictly additive — new `episode_workflows` collection, 4 indexes in `index-config.yml` (auto-created by `MongoIndexInitializer.java:42`), additive `ErrorType.INVALID_STATE_TRANSITION` + `message.yml`, `/api/v1/episodes` routes, and `app.workflow.observer.*` config. Zero breaking changes to existing APIs/schemas.
  - **Probes & Rollback**: Reuses `/actuator/health` probes and 30s graceful shutdown (`application.yml:3,17,85-86`). `app.workflow.observer.enabled=false` acts as an instant kill-switch; full rollback is a clean git revert + redeploy.

## 6. Gate G1 Sign-Off
- [ ] `gate_status: APPROVED` — Reviewer notes: `[pending Borr review]`
