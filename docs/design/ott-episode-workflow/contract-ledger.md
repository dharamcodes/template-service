---
feature: ott-episode-workflow
tier: M
gate: G2
gate_status: APPROVED
approved_by: null
base_sha: b3a94d1
last_reviewed_sha: null
---
# Contract Ledger — `ott-episode-workflow` (Compact Handoff, <= 120 Lines)

## 1. Scope & Locked Decisions
- **Goals**: `REQ-1` (MongoDB + JWT CRUD API `/api/v1/episodes`, no transition endpoint), `REQ-2` (5-state machine `CREATED->WAITING->SCHEDULED->PLAYING->COMPLETED`, CRUD up to `SCHEDULED`, Java 27 virtual-thread server-time observer for `SCHEDULED->PLAYING->COMPLETED`, `GET /{episodeId}/state`), `REQ-3` (Bruno regression suite + colored CLI E2E script with pass/fail counts & latency stats).
- **Non-Goals (YAGNI)**: Separate `/transitions` endpoint; auth brute-force rate limit changes; Redis/Quartz/distributed locks; webhooks.
- **ADRs**: `adr-001` (`TWO-WAY DOOR`): DB-backed Java 27 virtual-thread `SmartLifecycle` observer (`Clock`, `250ms` default poll, precomputed `endsAt`) executing atomic `MongoTemplate.findAndModify`.

## 2. Exact Contracts (Verified `path:line` or `[NEW]`)
- **Endpoints** (`AuthConfig.java:105-106` JWT `APP_USER+`, `AuthConfig.java:119` CORS):
  - `POST /api/v1/episodes` -> `201` (`EpisodeWorkflowResponse`) | `400,401,409`
  - `GET /api/v1/episodes/{episodeId}` -> `200` (`EpisodeWorkflowResponse`) | BOLA: `owner || APP_MANAGER+` | `400,401,403,404`
  - `GET /api/v1/episodes/{episodeId}/state` -> `200` (`EpisodeWorkflowStateResponse`) | BOLA: `owner || APP_MANAGER+` | `400,401,403,404`
  - `GET /api/v1/episodes?seriesId=&state=&page=0&size=20` -> `200` (`EpisodeWorkflowPageResponse`, clamped `page>=0`, `1<=size<=100`; `APP_USER` self-scoped, `APP_MANAGER+` all) | `400,401`
  - `PUT /api/v1/episodes/{episodeId}` -> `200` (`EpisodeWorkflowResponse`) | BOLA: `owner || APP_MANAGER+` | `400,401,403,404,409`
  - `DELETE /api/v1/episodes/{episodeId}` -> `204` | BOLA: `owner || APP_MANAGER+` | `400,401,403,404`
- **DTOs & Bounds (`[NEW]`)**:
  - `CreateEpisodeWorkflowRequest(episodeId:1..128 ^[A-Za-z0-9._:-]+$, seriesId:1..128 ^[A-Za-z0-9._:-]+$, title:1..200, seasonNumber:1..1000, episodeNumber:1..10000)`
  - `UpdateEpisodeWorkflowRequest(seriesId?:1..128, title?:1..200, seasonNumber?:1..1000, episodeNumber?:1..10000, scheduledAt?:Instant UTC, durationSeconds?:1..86400)` — excludes `state`/`endsAt`/`transitionHistory`/`version`/audit
  - `EpisodeWorkflowResponse`, `EpisodeWorkflowStateResponse`, `EpisodeWorkflowPageResponse(items:List.copyOf, page, size, totalElements, totalPages)`
- **Errors** (`ErrorType.java:8-54`, `ExceptionAdvice.java:33-158`, `message.yml:1-42`):
  - `400` -> `ErrorType.VALIDATION_FAILED` (`E0039`, `error.message.VALIDATION_FAILED`) / `INVALID_PARAMETER` (`E0001`) / `INVALID_JSON_FORMAT` (`E0016`)
  - `401` -> `ErrorType.INVALID_TOKEN` (`E0013`) | `403` -> `ErrorType.ACCESS_DENIED` (`E0005`) | `404` -> `ErrorType.DATA_NOT_FOUND` (`E0004`)
  - `409` -> `ErrorType.DATA_EXISTS` (`E0006`) | `[NEW]` `ErrorType.INVALID_STATE_TRANSITION` (`E0041`, `error.message.INVALID_STATE_TRANSITION`)
- **Indexes (ESR in `src/main/resources/config/index-config.yml`)**:
  - `uniq_episode_workflow_episode_id`: `{episodeId:1}` `unique=true` -> `findByEpisodeId()`
  - `idx_episode_workflow_series_state_sched`: `{seriesId:1, state:1, scheduledAt:1}` `unique=false` -> `list()`
  - `idx_episode_workflow_state_sched`: `{state:1, scheduledAt:1}` `unique=false` -> observer due `SCHEDULED`
  - `idx_episode_workflow_state_ends`: `{state:1, endsAt:1}` `unique=false` -> observer due `PLAYING`
- **Packages/Files**:
  - `[MOD]` `src/main/java/com/example/app/exception/constant/ErrorType.java:48`, `src/main/resources/messages/message.yml:42`, `src/main/java/com/example/app/common/mapper/MapperType.java:5`, `src/main/resources/config/index-config.yml:38`, `src/main/resources/application.yml:73`, `src/test/resources/application-test.yml:24`
  - `[NEW]` `src/main/java/com/example/app/common/{props/WorkflowObserverProps.java,config/WorkflowConfig.java}`
  - `[NEW]` `src/main/java/com/example/app/workflow/{constant,model/{entity,request,response},repository,mapper,service,service/impl,observer,controller}/*`
  - `[NEW]` `bruno/regression-test/workflow/*.bru`, `scripts/e2e-episode-workflow.sh`

## 3. Traceability Matrix (Zero Orphan Rows)
| REQ | Slice | Code Symbol | Unit/IT Test | Bruno / CLI E2E | Status |
| :--- | :-: | :--- | :--- | :--- | :-: |
| `REQ-1` | `F1` | `EpisodeWorkflowEntity`, `EpisodeWorkflowRepository`, `EpisodeWorkflowTransitionExecutor` | `EpisodeWorkflowTransitionExecutorTest` | `01-create-episode-success.bru` | `[x]` |
| `REQ-1` | `F2` | `EpisodeWorkflowController`, `EpisodeWorkflowServiceImpl`, `EpisodeWorkflowServiceMapper` | `EpisodeWorkflowServiceImplTest`, `EpisodeWorkflowControllerIT` | `01..10-*.bru` (`workflow/`) | `[x]` |
| `REQ-2` | `F2` | `EpisodeWorkflowController.getState`, `EpisodeWorkflowServiceImpl.update` | `EpisodeWorkflowServiceImplTest#stateProgression`, `EpisodeWorkflowControllerIT#bolaAndState` | `04-update-to-waiting.bru`, `05-update-to-scheduled.bru`, `06-get-state.bru` | `[x]` |
| `REQ-2` | `F3` | `EpisodeWorkflowSchedulerObserver.processDueTransitions` | `EpisodeWorkflowSchedulerObserverTest`, `EpisodeWorkflowObserverIT` | `07-observer-playing-completed.bru` | `[x]` |
| `REQ-3` | `F4` | `scripts/e2e-episode-workflow.sh`, `bruno/regression-test/workflow/*` | `./regression.sh ci` | `scripts/e2e-episode-workflow.sh` | `[x]` |

## 4. Open Items / Deviations
- `F1` extra file: `src/test/java/com/example/app/common/mongo/MongoIndexInitializerIntegrationTest.java` updated (`hasSize(5)` -> `hasSize(9)` + 4 new `episode_workflows` index assertions).
- `F2` extra file: `src/main/resources/api-docs/openapi.json` updated with 6 `/api/v1/episodes` routes & schemas to satisfy 3-Way Route Parity (`ctrl=17 == api_spec=17`, zero controller Swagger annotations).
- `F3` extra file: `src/test/java/com/example/app/workflow/service/impl/EpisodeWorkflowServiceImplTest.java` updated for `EpisodeWorkflowSchedulerObserver` constructor injection and `notifyScheduleUpdated()` verification.
- Tooling bug (for Janus `G8`): `.agents/scripts/verify-gates.sh:491` fails under macOS bash 3.2 (`local label="$1" ... log_file="${CACHE_DIR}/${label}.log"` -> `label: unbound variable`). Verified `spotlessCheck`, `test`, `jacocoTestCoverageVerification` directly via Gradle + `verify-gates.sh --quick`.
