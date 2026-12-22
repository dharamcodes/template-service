---
feature: ott-episode-workflow
tier: M
gate: G2
gate_status: APPROVED
approved_by: null
base_sha: b3a94d1
---
# Development Plan: OTT Serial Episode Scheduling Workflow Manager

- **Owner**: Loki (L5) | **Implementer**: Thor (L4) | **Parents**: [hld.md](hld.md), [lld.md](lld.md), [contract-ledger.md](contract-ledger.md)
- **Rule**: Implement **one feature at a time**. Stop at **`G3.N`** after each slice with `verify-gates.sh --slice` proof (never start `N+1` early).

## Ordered Vertical Slices & Gate Status
- [x] **F1** (`G3.1`): Domain Model, Error Contract, ESR Indexes & Atomic Transition Executor — LLD `§1, §2, §4` | Gate: `APPROVED`
- [x] **F2** (`G3.2`): CRUD REST API, BOLA Enforcement & Current-State Lookup (`/api/v1/episodes`) — LLD `§1, §3` | Gate: `APPROVED`
- [x] **F3** (`G3.3`): Java 27 Virtual-Thread Time Observer & Auto-Execution (`SCHEDULED -> PLAYING -> COMPLETED`) — LLD `§4` | Gate: `APPROVED`
- [x] **F4** (`G3.4`): Bruno Regression Suite & Colored CLI E2E Script with Statistics — LLD `§3, §4`, `REQ-3` | Gate: `APPROVED`

## Slice Specifications

### F1: Domain Model, Error Contract, ESR Indexes & Atomic Transition Executor
- **Allowed Files (`[MOD]`/`[NEW]`)**:
  - `[MOD]` `src/main/java/com/example/app/exception/constant/ErrorType.java`
  - `[MOD]` `src/main/resources/messages/message.yml`
  - `[MOD]` `src/main/java/com/example/app/common/mapper/MapperType.java`
  - `[MOD]` `src/main/resources/config/index-config.yml`
  - `[MOD]` `src/main/resources/application.yml`
  - `[MOD]` `src/test/resources/application-test.yml`
  - `[NEW]` `src/main/java/com/example/app/common/props/WorkflowObserverProps.java`
  - `[NEW]` `src/main/java/com/example/app/common/config/WorkflowConfig.java`
  - `[NEW]` `src/main/java/com/example/app/workflow/constant/EpisodeWorkflowState.java`
  - `[NEW]` `src/main/java/com/example/app/workflow/model/entity/StateTransitionRecord.java`
  - `[NEW]` `src/main/java/com/example/app/workflow/model/entity/EpisodeWorkflowEntity.java`
  - `[NEW]` `src/main/java/com/example/app/workflow/repository/EpisodeWorkflowRepository.java`
  - `[NEW]` `src/main/java/com/example/app/workflow/service/EpisodeWorkflowTransitionExecutor.java`
  - `[NEW]` `src/test/java/com/example/app/workflow/service/EpisodeWorkflowTransitionExecutorTest.java`
- **Tests (`>= 95%` FIRST)**:
  - Atomic `applyCrudUpdate` (version + state predicate match & mismatch), `transitionScheduledToPlaying` (`scheduledAt <= now` vs future), `transitionPlayingToCompleted` (`endsAt <= now` vs future), audit fields (`updatedBy="system:workflow-observer"`, `version` increment, `transitionHistory` append), unique `episodeId` index enforcement (`DuplicateKeyException`), and 4 ESR indexes verified against MongoDB Testcontainers.
- **Bruno**: N/A (deferred to F4 once API & observer are wired).
- **Verify**: `.agents/scripts/verify-gates.sh --slice --design-dir docs/design/ott-episode-workflow`

### F2: CRUD REST API, BOLA Enforcement & Current-State Lookup (`/api/v1/episodes`)
- **Allowed Files (`[NEW]`)**:
  - `[NEW]` `src/main/java/com/example/app/workflow/model/request/CreateEpisodeWorkflowRequest.java`
  - `[NEW]` `src/main/java/com/example/app/workflow/model/request/UpdateEpisodeWorkflowRequest.java`
  - `[NEW]` `src/main/java/com/example/app/workflow/model/response/EpisodeWorkflowResponse.java`
  - `[NEW]` `src/main/java/com/example/app/workflow/model/response/EpisodeWorkflowStateResponse.java`
  - `[NEW]` `src/main/java/com/example/app/workflow/model/response/EpisodeWorkflowPageResponse.java`
  - `[NEW]` `src/main/java/com/example/app/workflow/mapper/EpisodeWorkflowServiceMapper.java`
  - `[NEW]` `src/main/java/com/example/app/workflow/service/EpisodeWorkflowService.java`
  - `[NEW]` `src/main/java/com/example/app/workflow/service/impl/EpisodeWorkflowServiceImpl.java`
  - `[NEW]` `src/main/java/com/example/app/workflow/controller/EpisodeWorkflowController.java`
  - `[NEW]` `src/test/java/com/example/app/workflow/service/impl/EpisodeWorkflowServiceImplTest.java`
  - `[NEW]` `src/test/java/com/example/app/workflow/controller/EpisodeWorkflowControllerIT.java` (extends `BaseTestSetup`)
- **Tests (`>= 95%` FIRST)**:
  - Happy path CRUD (`POST 201`, `GET 200`, `GET /state 200`, `GET list 200`, `PUT 200`, `DELETE 204`) + string trim/UTC normalization.
  - State progression: `CREATED -> WAITING` (metadata `PUT`), `WAITING -> SCHEDULED` (schedule `PUT`), direct `CREATED -> SCHEDULED` (records both transitions), reschedule while `SCHEDULED`, reject `PUT` in `PLAYING`/`COMPLETED` (`409 E0041 INVALID_STATE_TRANSITION`), reject partial schedule (`400 E0039`).
  - BVA (`null`, blank, `min-1`, `min`, `max`, `max+1` on `episodeId`, `seriesId`, `title`, `seasonNumber`, `episodeNumber`, `durationSeconds`; paging `page=-1`, `size=0`, `size=101`).
  - Security & conflicts: unauthenticated `401`, cross-user BOLA `403` (`APP_USER` vs owner), `APP_MANAGER`/`SUPER_USER` allowed, `APP_USER` list self-scoping, duplicate `episodeId` `409 E0006`, missing `episodeId` `404 E0004`, concurrent `findAndModify` conflict (`409` / `404`).
- **Bruno**: N/A (added in F4).
- **Verify**: `.agents/scripts/verify-gates.sh --slice --design-dir docs/design/ott-episode-workflow`

### F3: Java 27 Virtual-Thread Time Observer & Auto-Execution (`SCHEDULED -> PLAYING -> COMPLETED`)
- **Allowed Files (`[MOD]`/`[NEW]`)**:
  - `[NEW]` `src/main/java/com/example/app/workflow/observer/EpisodeWorkflowSchedulerObserver.java`
  - `[MOD]` `src/main/java/com/example/app/workflow/service/impl/EpisodeWorkflowServiceImpl.java` (wire `notifyScheduleUpdated()` on `PUT` -> `SCHEDULED`)
  - `[NEW]` `src/test/java/com/example/app/workflow/observer/EpisodeWorkflowSchedulerObserverTest.java`
  - `[NEW]` `src/test/java/com/example/app/workflow/observer/EpisodeWorkflowObserverIT.java` (extends `BaseTestSetup`)
- **Tests (`>= 95%` FIRST, zero `Thread.sleep`)**:
  - Injectable `Clock` deterministic `processDueTransitions()`: `SCHEDULED -> PLAYING` when `now >= scheduledAt`, `PLAYING -> COMPLETED` when `now >= endsAt`, no-op when future.
  - Startup catch-up: overdue `SCHEDULED` episode (`now >= endsAt`) transitions `SCHEDULED -> PLAYING` then `PLAYING -> COMPLETED` across ticks without skipping `PLAYING`.
  - Race safety: rescheduled-to-future or deleted episode skipped safely; per-item exception caught and counted (`workflow.observer.errors.total`) without killing observer loop; `SmartLifecycle` `start()`/`stop()`/`isRunning()` clean virtual-thread lifecycle.
- **Bruno**: N/A (added in F4).
- **Verify**: `.agents/scripts/verify-gates.sh --slice --design-dir docs/design/ott-episode-workflow`

### F4: Bruno Regression Suite & Colored CLI E2E Script with Statistics
- **Allowed Files (`[NEW]`)**:
  - `[NEW]` `bruno/regression-test/workflow/folder.bru` (`seq: 3`)
  - `[NEW]` `bruno/regression-test/workflow/01-create-episode-success.bru`
  - `[NEW]` `bruno/regression-test/workflow/02-create-episode-duplicate-conflict.bru`
  - `[NEW]` `bruno/regression-test/workflow/03-create-episode-invalid-bad-request.bru`
  - `[NEW]` `bruno/regression-test/workflow/04-update-episode-to-waiting-success.bru`
  - `[NEW]` `bruno/regression-test/workflow/05-update-episode-to-scheduled-success.bru`
  - `[NEW]` `bruno/regression-test/workflow/06-get-episode-and-state-success.bru`
  - `[NEW]` `bruno/regression-test/workflow/07-list-episodes-filtered-success.bru`
  - `[NEW]` `bruno/regression-test/workflow/08-cross-user-bola-forbidden.bru`
  - `[NEW]` `bruno/regression-test/workflow/09-unauthenticated-unauthorized.bru`
  - `[NEW]` `bruno/regression-test/workflow/10-delete-episode-success.bru`
  - `[NEW]` `scripts/e2e-episode-workflow.sh` (executable, `set -Eeuo pipefail`, ANSI colored output, JWT signup/login, CRUD `CREATED -> WAITING -> SCHEDULED`, real-time observer polling `SCHEDULED -> PLAYING -> COMPLETED` with 2s schedule + 2s duration, `PUT` in `COMPLETED` -> `409 E0041`, BOLA `403`, `DELETE 204`, per-step latency ms & summary stats table).
- **Bruno Rule**: In-memory `configuration.js` (`bru.setVar`) only — never `bru.setEnvVar` or tracked env mutation.
- **Verify**: `.agents/scripts/verify-gates.sh --slice --design-dir docs/design/ott-episode-workflow` + `bash -n scripts/e2e-episode-workflow.sh` + `./regression.sh ci`.

## Gate G2 Sign-Off
- [ ] `gate_status: APPROVED` (with `lld.md` & `contract-ledger.md`) — Notes: `[pending Borr review]`
