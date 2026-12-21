---
feature: workflow-manager
tier: L
gate: G2
gate_status: APPROVED
approved_by: human
base_sha: f78f764
---
# Development Plan: Workflow Manager CRUD & Lifecycle Service

- **Owner**: Loki (L5) | **Implementer**: Thor (L4) | **Parents**: [hld.md](hld.md), [lld.md](lld.md), [contract-ledger.md](contract-ledger.md)
- **Rule**: Implement **one feature at a time**. Stop at **`G3.N`** after each slice with `verify-gates.sh --slice` proof (never start `N+1` early).

## Ordered Vertical Slices & Gate Status
- [x] **F1** (`G3.1`): Domain State Engine, Entity, ESR Indexes, CacheSpec & ErrorType Foundation — LLD `§1, §2` | Gate: `APPROVED`
- [x] **F2** (`G3.2`): Workflow CRUD API (`POST`, `GET/{id}`, `GET` paginated/filtered, `PUT`, `DELETE`) & Caffeine Snapshot Cache — LLD `§2, §3, §4` | Gate: `APPROVED`
- [x] **F3** (`G3.3`): Explicit Lifecycle Transitions (`POST /{id}/start`, `POST /{id}/end`), Optimistic Locking & Low-Cardinality Metrics — LLD `§3, §4` | Gate: `APPROVED`
- [x] **F4** (`G3.4`): OpenAPI 3.1 Spec, Swagger Registration & Full Regression Wiring — LLD `§4` | Gate: `APPROVED`

## Slice Specifications

### F1: Domain State Engine, Entity, ESR Indexes, CacheSpec & ErrorType Foundation
- **Allowed Files (`[NEW]`/`[MOD]`)**:
  - `[NEW]` `src/main/java/com/example/app/common/config/TimeConfig.java`
  - `[NEW]` `src/main/java/com/example/app/workflow/domain/{WorkflowState,WorkflowSubstate,WorkflowStateEvaluation,WorkflowSnapshot,WorkflowStateEvaluator}.java`
  - `[NEW]` `src/main/java/com/example/app/workflow/model/entity/WorkflowEntity.java`
  - `[NEW]` `src/main/java/com/example/app/workflow/repository/WorkflowRepository.java`
  - `[NEW]` `src/main/java/com/example/app/workflow/mapper/WorkflowMapper.java`
  - `[NEW]` `src/main/java/com/example/app/workflow/service/WorkflowSnapshotStore.java`
  - `[MOD]` `src/main/java/com/example/app/common/cache/CacheSpec.java`
  - `[MOD]` `src/main/java/com/example/app/exception/constant/ErrorType.java`
  - `[MOD]` `src/main/resources/messages/message.yml`
  - `[MOD]` `src/main/resources/config/index-config.yml`
  - `[NEW]` `src/test/java/com/example/app/workflow/domain/WorkflowStateEvaluatorTest.java`
  - `[NEW]` `src/test/java/com/example/app/workflow/repository/WorkflowRepositoryIndexTest.java`
- **Tests (`>= 95%` FIRST)**:
  - `WorkflowStateEvaluatorTest`: BVA at `startTime - 1ms` (`SCHEDULED`), `startTime` (`STARTED/FIRST_HALF`), `midpoint - 1ms` (`STARTED/FIRST_HALF`), `midpoint` (`STARTED/SECOND_HALF`), `endTime - 1ms` (`STARTED/SECOND_HALF`), `endTime` (`ENDED/null`); early explicit `start` retains scheduled `midpoint` (`FIRST_HALF` until `midpoint`); explicit `end` overrides `SCHEDULED` and `STARTED`; odd-second/odd-millisecond midpoint truncation; window `< 2s` rejected.
  - `WorkflowRepositoryIndexTest` (Testcontainers): verifies all 4 ESR indexes exist via `MongoIndexInitializer`, partial unique index rejects duplicate active `(ownerUsername, normalizedName)` (`DuplicateKeyException`) while allowing reuse after `isActive = false`, and `WorkflowSnapshotStore` caches/evicts snapshots.
- **Bruno**: None (no HTTP endpoints exposed yet; existing Bruno suite remains green).
- **Verify**: `.agents/scripts/verify-gates.sh --slice --design-dir docs/design/workflow-manager`

### F2: Workflow CRUD API & Caffeine Snapshot Cache
- **Allowed Files (`[NEW]`/`[MOD]`)**:
  - `[NEW]` `src/main/java/com/example/app/workflow/model/request/{CreateWorkflowRequest,UpdateWorkflowRequest}.java`
  - `[NEW]` `src/main/java/com/example/app/workflow/model/response/{WorkflowResponse,WorkflowPageResponse}.java`
  - `[NEW]` `src/main/java/com/example/app/workflow/service/WorkflowService.java`
  - `[NEW]` `src/main/java/com/example/app/workflow/service/impl/WorkflowServiceImpl.java`
  - `[NEW]` `src/main/java/com/example/app/workflow/controller/WorkflowController.java`
  - `[MOD]` `src/main/java/com/example/app/workflow/mapper/WorkflowMapper.java` (add request/response mapping methods)
  - `[NEW]` `src/test/java/com/example/app/workflow/service/WorkflowServiceTest.java`
  - `[NEW]` `src/test/java/com/example/app/workflow/controller/WorkflowControllerIT.java`
  - `[NEW]` `bruno/regression-test/workflow/folder.bru`
  - `[NEW]` `bruno/regression-test/workflow/{01-create-workflow-success,02-create-workflow-duplicate-name-conflict,03-create-workflow-invalid-window-bad-request,04-create-workflow-unauthenticated-unauthorized,05-get-workflow-self-success,06-get-workflow-cross-user-forbidden,07-list-workflows-paginated-and-filtered-success,08-update-workflow-self-success,09-delete-workflow-soft-delete-success,10-create-workflow-reuse-deleted-name-success}.bru`
- **Tests (`>= 95%` FIRST)**:
  - Unit (`WorkflowServiceTest`): happy path CRUD, trim/lowercase normalization, BVA (`name` 1/120/121, `description` null/1000/1001, window `1999ms`/`2000ms`), `PUT` rejected on `ENDED` (`409 INVALID_STATE_TRANSITION`) and `PUT` window edit rejected on `STARTED` (`409 INVALID_STATE_TRANSITION`), `PUT` metadata-only edit allowed on `STARTED`, cache hit serves fresh derived state as injectable `Clock` advances across `startTime`/`midpoint`/`endTime`, cache evicted on `PUT`/`DELETE`.
  - Integration (`WorkflowControllerIT` extending `BaseTestSetup.java:22`): `201`/`200`/`204`, pagination BVA (`page=-1`, `size=0`, `size=1`, `size=100`, `size=101`, invalid `state` -> `400`), BOLA (`401` unauthenticated, `403` cross-user, `200` admin), `404 DATA_NOT_FOUND` on missing/soft-deleted ID, `409 DATA_EXISTS` on duplicate active name (case-insensitive) + name reuse after delete.
- **Bruno (in-memory `bru.setVar` only)**: `workflow/01`..`10` covering CRUD, duplicate `409`, invalid window `400`, BOLA `401`/`403`, pagination/state filter, soft-delete, and deleted-name reuse.
- **Verify**: `.agents/scripts/verify-gates.sh --slice --design-dir docs/design/workflow-manager`

### F3: Explicit Lifecycle Transitions (`start` / `end`), Optimistic Locking & Metrics
- **Allowed Files (`[NEW]`/`[MOD]`)**:
  - `[MOD]` `src/main/java/com/example/app/workflow/service/WorkflowService.java`
  - `[MOD]` `src/main/java/com/example/app/workflow/service/impl/WorkflowServiceImpl.java`
  - `[MOD]` `src/main/java/com/example/app/workflow/controller/WorkflowController.java`
  - `[NEW]` `src/test/java/com/example/app/workflow/service/WorkflowTransitionTest.java`
  - `[MOD]` `src/test/java/com/example/app/workflow/controller/WorkflowControllerIT.java`
  - `[NEW]` `bruno/regression-test/workflow/{11-start-workflow-scheduled-success,12-start-workflow-already-started-conflict,13-end-workflow-started-success,14-end-workflow-already-ended-conflict,15-end-workflow-from-scheduled-success,16-transition-workflow-cross-user-forbidden}.bru`
- **Tests (`>= 95%` FIRST)**:
  - Unit (`WorkflowTransitionTest`): `start` from `SCHEDULED` (early start keeps scheduled `midpoint`, returns `STARTED/FIRST_HALF`), `start` from `STARTED`/`ENDED` -> `409 INVALID_STATE_TRANSITION`, `end` from `SCHEDULED` & `STARTED` -> `ENDED/null`, `end` from `ENDED` -> `409 INVALID_STATE_TRANSITION`, `@Version` `OptimisticLockingFailureException` -> `409 DATA_EXISTS`, cache eviction on transition, `workflow.transitions.total{action,outcome}` counter assertions.
  - Integration (`WorkflowControllerIT`): HTTP `200`/`409`/`403`/`404` for `/start` and `/end`, verifying subsequent `GET` reflects new state immediately (cache evicted).
- **Bruno (in-memory `bru.setVar` only)**: `workflow/11`..`16` covering valid/invalid `start`/`end` transitions and cross-user `403`.
- **Verify**: `.agents/scripts/verify-gates.sh --slice --design-dir docs/design/workflow-manager`

### F4: OpenAPI 3.1 Spec, Swagger Registration & Full Regression Wiring
- **Allowed Files (`[NEW]`/`[MOD]`)**:
  - `[NEW]` `src/main/resources/api-docs/workflow-api.json`
  - `[MOD]` `src/main/resources/api-docs/openapi.json`
  - `[MOD]` `src/main/resources/config/springdoc-config.yml`
  - `[NEW]` `src/test/java/com/example/app/workflow/controller/WorkflowOpenApiTest.java`
  - `[NEW]` `bruno/regression-test/workflow/17-openapi-workflow-spec-ok.bru`
- **Tests (`>= 95%` FIRST)**:
  - `WorkflowOpenApiTest`: verifies `/docs/workflow-api.json` returns `200`, OpenAPI `3.1.0`, all 7 `/api/v1/workflows` operations, `AppErrorModel`, and `openapi.json` unified catalog includes workflow paths.
- **Bruno (in-memory `bru.setVar` only)**: `workflow/17-openapi-workflow-spec-ok.bru`.
- **Verify**: `.agents/scripts/verify-gates.sh --full --design-dir docs/design/workflow-manager`

## Gate G2 Sign-Off
- [ ] `gate_status: APPROVED` (with [lld.md](lld.md) & [contract-ledger.md](contract-ledger.md)) — Notes: `[...]`
