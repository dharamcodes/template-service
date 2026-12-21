---
feature: workflow-manager
tier: L
gate: G2
gate_status: APPROVED
approved_by: human
base_sha: f78f764
last_reviewed_sha: null
---
# Contract Ledger — `workflow-manager` (Compact Handoff, <= 120 Lines)

## 1. Scope & Locked Decisions
- **Goals**: `REQ-1` owner-scoped CRUD for workflows (MongoDB + ESR indexes + bounded Caffeine cache); `REQ-2` deterministic state (`SCHEDULED|STARTED|ENDED`) & `STARTED` substate (`FIRST_HALF|SECOND_HALF` at `midpoint = startTime + (endTime - startTime) / 2`) via injectable `Clock` + explicit `start`/`end` transitions; `>= 95%` coverage; zero breaking change to `LoginResponse`.
- **Non-Goals (YAGNI)**: Redis; `@Scheduled`/cron pollers; webhooks/event bus; cross-user workflow sharing.
- **ADRs & G1 Decisions**:
  - `adr-001` (`ONE-WAY`): Derive `state`/`substate`/`midpoint` on read via `WorkflowStateEvaluator` + `Clock`; persist only timestamps.
  - `adr-002` (`TWO-WAY`): Cache immutable `WorkflowSnapshot` in Caffeine `workflowById` (`max=10_000`, `TTL=30s`); derive state live; evict on writes.
  - `G1-D1`: Unique active `name` per owner via partial unique index (`409 DATA_EXISTS`).
  - `G1-D2`: Early explicit `start` retains scheduled `midpoint` (stays `FIRST_HALF` until `midpoint`).

## 2. Exact Contracts (Verified `path:line` or `[NEW]`)
- **Endpoints** (`/api/v1/workflows`, auth via `AuthConfig.java:105-106`, BOLA via `IdentityContextUtils.requireSelfOrAdmin`, `IdentityContextUtils.java:93`):
  - `POST /api/v1/workflows` -> `201` (`CreateWorkflowRequest` -> `WorkflowResponse`) | Errors: `400,401,409,500`
  - `GET /api/v1/workflows/{identifier}` -> `200` (`WorkflowResponse`) | Errors: `400,401,403,404,500`
  - `GET /api/v1/workflows?page=0&size=20&state=` -> `200` (`WorkflowPageResponse`, `page>=0`, `1<=size<=100`) | Errors: `400,401,500`
  - `PUT /api/v1/workflows/{identifier}` -> `200` (`UpdateWorkflowRequest` -> `WorkflowResponse`) | Errors: `400,401,403,404,409,500`
  - `DELETE /api/v1/workflows/{identifier}` -> `204` (soft-delete `isActive=false`) | Errors: `400,401,403,404,500`
  - `POST /api/v1/workflows/{identifier}/start` -> `200` (`WorkflowResponse`, valid only in `SCHEDULED`) | Errors: `400,401,403,404,409,500`
  - `POST /api/v1/workflows/{identifier}/end` -> `200` (`WorkflowResponse`, valid in `SCHEDULED|STARTED`) | Errors: `400,401,403,404,409,500`
- **DTOs & Bounds (`[NEW]` records)**:
  - `CreateWorkflowRequest` / `UpdateWorkflowRequest(name: @NotBlank @Size(max=120), description: @Size(max=1000), startTime: @NotNull Instant, endTime: @NotNull Instant)` | Norm: `trim`, `normalizedName=toLowerCase(Locale.ROOT)`, UTC; `Duration(start,end) >= 2s`.
  - `WorkflowResponse(identifier, ownerUsername, name, description, startTime, endTime, midpoint, actualStartedAt, actualEndedAt, state, substate, isActive, createdAt, updatedAt)`.
  - `WorkflowPageResponse(items: List.copyOf, page, size, totalElements, totalPages)`.
  - `WorkflowSnapshot(identifier, ownerUsername, name, description, startTime, endTime, actualStartedAt, actualEndedAt, active, createdAt, updatedAt, createdBy, updatedBy)`.
- **Verbatim Errors** (`ExceptionAdvice.java:55-143`, `ErrorType.java:8-49`, `message.yml:1-42`):
  - `400` -> `VALIDATION_FAILED` (`E0039`, `error.message.VALIDATION_FAILED`) | `INVALID_PARAMETER` (`E0001`, `error.message.INVALID_PARAMETER`) | `INVALID_JSON_FORMAT` (`E0016`)
  - `401` -> `INVALID_TOKEN` (`E0013`) | `INVALID_CREDENTIALS` (`E0009`)
  - `403` -> `ACCESS_DENIED` (`E0005`, `error.message.ACCESS_DENIED`)
  - `404` -> `DATA_NOT_FOUND` (`E0004`, `error.message.DATA_NOT_FOUND`)
  - `409` -> `DATA_EXISTS` (`E0006`, `error.message.DATA_EXISTS` — dup active name / `@Version`) | `[NEW] INVALID_STATE_TRANSITION` (`E0041`, `error.message.INVALID_STATE_TRANSITION`)
- **Indexes (ESR, `[MOD] src/main/resources/config/index-config.yml:38`)**:
  - `uniq_workflow_identifier`: `{identifier: 1}` unique=`true` -> `findByIdentifierAndIsActiveTrue()`
  - `uniq_workflow_owner_active_name`: `{ownerUsername: 1, normalizedName: 1}` unique=`true`, `partialFilter: {isActive: true}` -> active name uniqueness
  - `idx_workflow_owner_active_created_esr`: `{ownerUsername: 1, isActive: 1, createdAt: -1}` unique=`false` -> unfiltered list
  - `idx_workflow_owner_active_window_esr`: `{ownerUsername: 1, isActive: 1, startTime: 1, endTime: 1}` unique=`false` -> state-filtered list
- **Cache & Metrics**:
  - `[MOD] CacheSpec.java:10`: `WORKFLOW_BY_ID("workflowById", 10_000L, Duration.ofSeconds(30), false)` (`CacheConfig.java:22`).
  - Micrometer counter: `workflow.transitions.total{action="start|end", outcome="success|rejected"}`.
- **Modified Existing Files (`[MOD]`)**:
  - `src/main/java/com/example/app/common/cache/CacheSpec.java:10`
  - `src/main/java/com/example/app/exception/constant/ErrorType.java:48`
  - `src/main/resources/messages/message.yml:42`
  - `src/main/resources/config/index-config.yml:38`
  - `src/main/resources/config/springdoc-config.yml:13`
  - `src/main/resources/api-docs/openapi.json`
- **New Production Files (`[NEW]`)**:
  - `src/main/java/com/example/app/common/config/TimeConfig.java`
  - `src/main/java/com/example/app/workflow/domain/{WorkflowState,WorkflowSubstate,WorkflowStateEvaluation,WorkflowSnapshot,WorkflowStateEvaluator}.java`
  - `src/main/java/com/example/app/workflow/model/entity/WorkflowEntity.java`
  - `src/main/java/com/example/app/workflow/model/request/{CreateWorkflowRequest,UpdateWorkflowRequest}.java`
  - `src/main/java/com/example/app/workflow/model/response/{WorkflowResponse,WorkflowPageResponse}.java`
  - `src/main/java/com/example/app/workflow/repository/WorkflowRepository.java`
  - `src/main/java/com/example/app/workflow/mapper/WorkflowMapper.java`
  - `src/main/java/com/example/app/workflow/service/{WorkflowService,WorkflowSnapshotStore}.java`
  - `src/main/java/com/example/app/workflow/service/impl/WorkflowServiceImpl.java`
  - `src/main/java/com/example/app/workflow/controller/WorkflowController.java`
  - `src/main/resources/api-docs/workflow-api.json`

## 3. Traceability Matrix (Zero Orphan Rows)
| REQ | Slice | Code Symbol | Unit/IT Test | Bruno `.bru` | Status |
| :--- | :-: | :--- | :--- | :--- | :-: |
| `REQ-2` | `F1` | `WorkflowStateEvaluator.evaluate` | `WorkflowStateEvaluatorTest` | — (domain engine) | `[x]` |
| `REQ-1` | `F1` | `WorkflowEntity`, `WorkflowSnapshotStore`, `index-config.yml` | `WorkflowRepositoryIndexTest` | — (persistence) | `[x]` |
| `REQ-1` | `F2` | `WorkflowController` + `WorkflowServiceImpl` (CRUD + cache) | `WorkflowServiceTest`, `WorkflowControllerIT` | `workflow/01..10-*.bru` | `[x]` |
| `REQ-2` | `F3` | `WorkflowController` + `WorkflowServiceImpl` (`start`/`end`) | `WorkflowTransitionTest`, `WorkflowControllerIT` | `workflow/11..16-*.bru` | `[x]` |
| `REQ-1` | `F4` | `workflow-api.json`, `openapi.json`, `springdoc-config.yml` | `WorkflowOpenApiTest` | `workflow/17-openapi-workflow-spec-ok.bru` | `[x]` |

## 4. Open Items / Deviations
- `F1`: Updated `src/test/java/com/example/app/common/mongo/MongoIndexInitializerIntegrationTest.java:33` (`hasSize(5)` -> `hasSize(9)`) to reflect the 4 new `workflows` ESR indexes in `index-config.yml`.
- `F1`: `.agents/scripts/verify-gates.sh:491` failed on macOS bash 3.2 (`label: unbound variable` in `local label="$1" cmd="$2" log_file="${CACHE_DIR}/${label}.log"`); Gradle `spotlessCheck test jacocoTestReport jacocoTestCoverageVerification` was run directly and passed.
- `F4`: Updated `OpenApiIntegrationTest.java:43-47` and `bruno/regression-test/auth/46-openapi-swagger-config-public-ok.bru:29-34` to expect the 4th registered Swagger URL `/docs/workflow-api.json`.
