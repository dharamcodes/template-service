---
feature: ott-episode-workflow
tier: M
gate: G2
gate_status: APPROVED
approved_by: null
base_sha: b3a94d1
---
# LLD: OTT Serial Episode Scheduling Workflow Manager

- **Owner**: Loki (L5) | **Parents**: [hld.md](hld.md), [adr-001-atomic-state-transitions.md](adr-001-atomic-state-transitions.md) | **Date**: `2026-12-22`
- **Grounding**: Verified live symbols cited as `path:line`; new files/symbols marked `[NEW]`.

## 1. Module, Package & SOLID Topology
- **Package Layout** (aligned with `build.gradle:123-132` JaCoCo exclusions & existing `com.example.app.*` conventions):
  - `com.example.app.workflow.constant` `[NEW]`: `EpisodeWorkflowState` enum (`CREATED`, `WAITING`, `SCHEDULED`, `PLAYING`, `COMPLETED`).
  - `com.example.app.workflow.model.{entity,request,response}` `[NEW]`: `EpisodeWorkflowEntity` (extends `BaseEntity`, `src/main/java/com/example/app/common/model/entity/BaseEntity.java:11`), `StateTransitionRecord`, `CreateEpisodeWorkflowRequest`, `UpdateEpisodeWorkflowRequest`, `EpisodeWorkflowResponse`, `EpisodeWorkflowStateResponse`, `EpisodeWorkflowPageResponse`.
  - `com.example.app.workflow.repository` `[NEW]`: `EpisodeWorkflowRepository` (`MongoRepository<EpisodeWorkflowEntity, String>`).
  - `com.example.app.workflow.mapper` `[NEW]`: `EpisodeWorkflowServiceMapper` (`@Mapper(config = DefaultMapperConfig.class)` — `src/main/java/com/example/app/common/config/DefaultMapperConfig.java:10`, extends `BaseMapper`, `MapperType.EPISODE_WORKFLOW_MAPPER` in `src/main/java/com/example/app/common/mapper/MapperType.java:3`).
  - `com.example.app.workflow.service` / `.impl` `[NEW]`: `EpisodeWorkflowService`, `EpisodeWorkflowServiceImpl`, `EpisodeWorkflowTransitionExecutor` (atomic `MongoTemplate.findAndModify` collaborator).
  - `com.example.app.workflow.observer` `[NEW]`: `EpisodeWorkflowSchedulerObserver` (`SmartLifecycle`, Java 27 virtual threads, injectable `Clock`, Micrometer counters/timers).
  - `com.example.app.workflow.controller` `[NEW]`: `EpisodeWorkflowController` (`/api/v1/episodes`; thin controller delegating to `EpisodeWorkflowService` + `IdentityContextUtils.requireAuthenticatedUsername()` at `src/main/java/com/example/app/security/helper/IdentityContextUtils.java:35`).
  - `com.example.app.common.props` / `.config`: `WorkflowObserverProps` `[NEW]` (`@ConfigurationProperties("app.workflow.observer")`), `WorkflowConfig` `[NEW]` (`Clock.systemUTC()` bean).
  - **Existing `[MOD]` Files**: `ErrorType.java:48`, `message.yml:42`, `MapperType.java:5`, `index-config.yml:38`, `application.yml:73`, `application-test.yml:24`.

```mermaid
classDiagram
    class EpisodeWorkflowController {
        +create(CreateEpisodeWorkflowRequest) ResponseEntity~EpisodeWorkflowResponse~
        +get(String) ResponseEntity~EpisodeWorkflowResponse~
        +getState(String) ResponseEntity~EpisodeWorkflowStateResponse~
        +list(String, EpisodeWorkflowState, int, int) ResponseEntity~EpisodeWorkflowPageResponse~
        +update(String, UpdateEpisodeWorkflowRequest) ResponseEntity~EpisodeWorkflowResponse~
        +delete(String) ResponseEntity~Void~
    }
    class EpisodeWorkflowService {
        <<interface>>
    }
    class EpisodeWorkflowServiceImpl {
        -EpisodeWorkflowRepository repository
        -EpisodeWorkflowTransitionExecutor transitionExecutor
        -EpisodeWorkflowServiceMapper mapper
        -EpisodeWorkflowSchedulerObserver observer
        -Clock clock
    }
    class EpisodeWorkflowTransitionExecutor {
        -MongoTemplate mongoTemplate
        +applyCrudUpdate(...) Optional~EpisodeWorkflowEntity~
        +transitionScheduledToPlaying(String, Instant) Optional~EpisodeWorkflowEntity~
        +transitionPlayingToCompleted(String, Instant) Optional~EpisodeWorkflowEntity~
    }
    class EpisodeWorkflowSchedulerObserver {
        -MongoTemplate mongoTemplate
        -EpisodeWorkflowTransitionExecutor transitionExecutor
        -WorkflowObserverProps props
        -Clock clock
        +processDueTransitions() int
        +notifyScheduleUpdated() void
    }
    EpisodeWorkflowController --> EpisodeWorkflowService
    EpisodeWorkflowServiceImpl ..|> EpisodeWorkflowService
    EpisodeWorkflowServiceImpl --> EpisodeWorkflowTransitionExecutor
    EpisodeWorkflowServiceImpl --> EpisodeWorkflowSchedulerObserver
    EpisodeWorkflowSchedulerObserver --> EpisodeWorkflowTransitionExecutor
```

## 2. Schema & ESR Index Plan (Zero `COLLSCAN` / Zero `N+1`)
- **Collection**: `episode_workflows` (`EpisodeWorkflowEntity` `[NEW]`, extends `BaseEntity` `BaseEntity.java:11-20` for `createdBy`, `createdAt`, `updatedBy`, `updatedAt`).
- **Fields**: `@Id String id` (Mongo ObjectId), `@Version Long version`, `String episodeId` (unique business key), `String seriesId`, `String title`, `Integer seasonNumber`, `Integer episodeNumber`, `EpisodeWorkflowState state`, `Instant scheduledAt`, `Long durationSeconds`, `Instant endsAt` (`scheduledAt.plusSeconds(durationSeconds)`), `Instant stateUpdatedAt`, `List<StateTransitionRecord> transitionHistory` (bounded `<= 5` entries; defensive `List.copyOf` in responses).
- **Indexes** (added to `src/main/resources/config/index-config.yml`, auto-created by `MongoIndexInitializer.java:42`):

| Query Method / Path | E -> S -> R Fields | Index Name | Unique |
| :--- | :--- | :--- | :-: |
| `findByEpisodeId(episodeId)` / CRUD atomic update | `episodeId`(E) | `uniq_episode_workflow_episode_id` | `true` |
| `list(seriesId, state, page, size)` (sorted `scheduledAt ASC`) | `seriesId`(E), `state`(E), `scheduledAt`(S) | `idx_episode_workflow_series_state_sched` | `false` |
| Observer due `SCHEDULED` (`state=SCHEDULED && scheduledAt<=now`) | `state`(E), `scheduledAt`(S/R) | `idx_episode_workflow_state_sched` | `false` |
| Observer due `PLAYING` (`state=PLAYING && endsAt<=now`) | `state`(E), `endsAt`(S/R) | `idx_episode_workflow_state_ends` | `false` |

## 3. API Contracts, Bounds & Verbatim Error Map
All `/api/v1/episodes/**` routes inherit fail-closed JWT authentication (`APP_USER`, `APP_MANAGER`, `APP_ADMIN`, `SUPER_USER`) from `AuthConfig.java:105-106` and CORS `GET/POST/PUT/DELETE/OPTIONS` from `AuthConfig.java:119`. **No separate transition endpoint exists.**

| Method | Path | Auth & BOLA | Request DTO | Success | Errors |
| :--- | :--- | :--- | :--- | :-: | :--- |
| `POST` | `/api/v1/episodes` | `APP_USER+` (caller becomes `createdBy`) | `CreateEpisodeWorkflowRequest` | `201` | `400,401,409,500` |
| `GET` | `/api/v1/episodes/{episodeId}` | `owner \|\| APP_MANAGER+` | — | `200` | `400,401,403,404,500` |
| `GET` | `/api/v1/episodes/{episodeId}/state` | `owner \|\| APP_MANAGER+` | — | `200` | `400,401,403,404,500` |
| `GET` | `/api/v1/episodes?seriesId=&state=&page=0&size=20` | `APP_USER` (self-scoped) / `APP_MANAGER+` (all) | Query params | `200` | `400,401,500` |
| `PUT` | `/api/v1/episodes/{episodeId}` | `owner \|\| APP_MANAGER+` | `UpdateEpisodeWorkflowRequest` | `200` | `400,401,403,404,409,500` |
| `DELETE` | `/api/v1/episodes/{episodeId}` | `owner \|\| APP_MANAGER+` | — | `204` | `400,401,403,404,500` |

- **Immutable DTOs & Validation Bounds**:
  - `CreateEpisodeWorkflowRequest`: `episodeId` (`@NotBlank @Size(min=1, max=128) @Pattern("^[A-Za-z0-9._:-]+$")`), `seriesId` (`@NotBlank @Size(min=1, max=128) @Pattern("^[A-Za-z0-9._:-]+$")`), `title` (`@NotBlank @Size(min=1, max=200)`), `seasonNumber` (`@NotNull @Min(1) @Max(1000)`), `episodeNumber` (`@NotNull @Min(1) @Max(10000)`).
  - `UpdateEpisodeWorkflowRequest`: optional `seriesId` (`@Size(min=1, max=128) @Pattern("^[A-Za-z0-9._:-]+$")`), optional `title` (`@Size(min=1, max=200)`), optional `seasonNumber` (`@Min(1) @Max(1000)`), optional `episodeNumber` (`@Min(1) @Max(10000)`), optional `scheduledAt` (`Instant`, UTC), optional `durationSeconds` (`@Min(1) @Max(86400)`). Excludes `episodeId`, `state`, `endsAt`, `transitionHistory`, `version`, audit fields.
  - **Normalization**: Trim string fields (`episodeId`, `seriesId`, `title`) in service before persistence; reject blank-after-trim optional fields with `400 VALIDATION_FAILED`; timestamps stored in UTC (`ZoneOffset.UTC` / `Instant`); pagination clamped `Math.max(0, page)` and `Math.clamp(size, 1, 100)`.
  - **CRUD State Progression Rules** (exhaustive `switch` on `entity.getState()`):
    - `POST`: Always creates in `CREATED` with initial `StateTransitionRecord(null, CREATED, now, caller, "Episode workflow created")`.
    - `PUT` partial-schedule guard: If only one of `scheduledAt` / `durationSeconds` is non-null and current state is `CREATED` or `WAITING`, throw `AppException(ErrorType.VALIDATION_FAILED)` (`400`).
    - `PUT` on `CREATED`: Metadata-only -> `WAITING` (+1 transition record); with `scheduledAt` + `durationSeconds` -> `SCHEDULED` (+2 records: `CREATED->WAITING`, `WAITING->SCHEDULED`, `endsAt = scheduledAt.plusSeconds(durationSeconds)`).
    - `PUT` on `WAITING`: Metadata-only -> stays `WAITING`; with `scheduledAt` + `durationSeconds` -> `SCHEDULED` (+1 record: `WAITING->SCHEDULED`, `endsAt = scheduledAt.plusSeconds(durationSeconds)`).
    - `PUT` on `SCHEDULED`: Stays `SCHEDULED`; updates metadata and/or recomputes `endsAt` from effective `scheduledAt` + `durationSeconds`.
    - `PUT` on `PLAYING` or `COMPLETED`: Throws `AppException(ErrorType.INVALID_STATE_TRANSITION)` (`409`).
- **Verbatim Error Mapping** (`ErrorType.java:8-54`, `ExceptionAdvice.java:33-158`, `message.yml:1-42`):
  - `400` -> `ErrorType.VALIDATION_FAILED` (`E0039`, `error.message.VALIDATION_FAILED`) / `INVALID_PARAMETER` (`E0001`) / `INVALID_JSON_FORMAT` (`E0016`).
  - `401` -> `ErrorType.INVALID_TOKEN` (`E0013`, `AuthConfig.java:147`) / `INVALID_CREDENTIALS` (`E0009`).
  - `403` -> `ErrorType.ACCESS_DENIED` (`E0005`, `error.message.ACCESS_DENIED`).
  - `404` -> `ErrorType.DATA_NOT_FOUND` (`E0004`, `error.message.DATA_NOT_FOUND`).
  - `409` -> `ErrorType.DATA_EXISTS` (`E0006`, `error.message.DATA_EXISTS` on `DuplicateKeyException` / optimistic conflict, `ExceptionAdvice.java:70-74`) and `[NEW]` `ErrorType.INVALID_STATE_TRANSITION` (`E0041`, `error.message.INVALID_STATE_TRANSITION`: `"Invalid episode workflow state transition."`).

## 4. Concurrency, Cache, Observability & Flows
- **Concurrency & Idempotency**: Stateless Spring singletons. Duplicate `episodeId` insert relies solely on `uniq_episode_workflow_episode_id` -> `DuplicateKeyException` -> `409 DATA_EXISTS` (zero TOCTOU `exists`-then-`insert`). `PUT` and observer transitions execute atomic `MongoTemplate.findAndModify` (`adr-001`):
  - `PUT` predicate: `{ episodeId, state: expectedState, version: expectedVersion }` -> `$set` updated fields, `state`, `endsAt`, `stateUpdatedAt`, `updatedAt`, `updatedBy`, `$inc { version: 1 }`, `$push` transition records. If `null` returned, re-read doc: missing -> `404 DATA_NOT_FOUND`; `PLAYING`/`COMPLETED` -> `409 INVALID_STATE_TRANSITION`; else -> `409 DATA_EXISTS`.
  - Observer `SCHEDULED -> PLAYING`: predicate `{ episodeId, state: SCHEDULED, scheduledAt: { $lte: now } }`, `$set { state: PLAYING, stateUpdatedAt: now, updatedAt: now, updatedBy: "system:workflow-observer" }`, `$inc { version: 1 }`, `$push` record.
  - Observer `PLAYING -> COMPLETED`: predicate `{ episodeId, state: PLAYING, endsAt: { $lte: now } }`, same atomic updates.
- **Virtual-Thread Observer Lifecycle (`EpisodeWorkflowSchedulerObserver`)**:
  - Implements `SmartLifecycle` (`phase = Integer.MAX_VALUE - 1`). When `props.isEnabled()` is `true`, `start()` spawns one virtual coordinator thread (`Thread.ofVirtual().name("episode-workflow-observer").start(this::runLoop)`) using a `Semaphore` / `LockSupport` / bounded `BlockingQueue` wait (`pollIntervalMillis`, default `250ms`) wakeable via `notifyScheduleUpdated()`.
  - `processDueTransitions()` queries `<= batchSize` (default `100`, capped `1..100`) due `SCHEDULED` docs and `<= batchSize` due `PLAYING` docs, dispatching each atomic `findAndModify` onto `Executors.newVirtualThreadPerTaskExecutor()` with per-item try/catch so one error never halts the tick.
  - `stop()` sets `running = false`, interrupts coordinator thread, joins within timeout (`<= 5s`, well inside `spring.lifecycle.timeout-per-shutdown-phase: 30s` at `application.yml:17`).
- **Cache**: N/A (direct O(log N) indexed MongoDB reads keep state lookup strongly consistent with sub-second observer transitions).
- **Observability & Security**:
  - Low-cardinality Micrometer counters: `workflow.transitions.total` (tags: `from`, `to`, `source=api|observer`), `workflow.observer.errors.total` (tag: `stage=poll|transition`); timer: `workflow.observer.tick.duration`. Never tag `episodeId` or `seriesId`.
  - CRLF-safe logging via `IdentityContextUtils.sanitizeForLog(...)` (`IdentityContextUtils.java:101`).
  - BOLA helper `authorizeAccess(EpisodeWorkflowEntity, String caller)` checks `caller.equals(entity.getCreatedBy()) || IdentityContextUtils.getHighestRole().map(r -> r.isAtLeast(RoleType.APP_MANAGER)).orElse(false)`.

```mermaid
sequenceDiagram
    autonumber
    participant C as "Client / CLI E2E"
    participant CTL as "EpisodeWorkflowController"
    participant SVC as "EpisodeWorkflowServiceImpl"
    participant EXE as "TransitionExecutor (MongoTemplate)"
    participant OBS as "VirtualThread Observer"
    C->>CTL: "POST /api/v1/episodes (JWT)"
    CTL->>SVC: "create(req, caller)"
    SVC->>EXE: "insert CREATED (unique episodeId)"
    EXE-->>C: "201 Created (state=CREATED)"
    C->>CTL: "PUT /api/v1/episodes/{id} (scheduledAt, durationSeconds)"
    CTL->>SVC: "update(id, req, caller)"
    SVC->>EXE: "atomic findAndModify -> SCHEDULED + endsAt"
    SVC->>OBS: "notifyScheduleUpdated()"
    EXE-->>C: "200 OK (state=SCHEDULED)"
    OBS->>EXE: "tick(now >= scheduledAt): findAndModify SCHEDULED->PLAYING"
    OBS->>EXE: "tick(now >= endsAt): findAndModify PLAYING->COMPLETED"
    C->>CTL: "GET /api/v1/episodes/{id}/state"
    CTL-->>C: "200 OK (state=PLAYING / COMPLETED)"
```

## 5. Gate G2 Sign-Off
- [ ] `gate_status: APPROVED` (with `contract-ledger.md` & `development-plan.md`) — Notes: `[pending Borr review]`
