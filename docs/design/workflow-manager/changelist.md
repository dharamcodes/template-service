---
feature: workflow-manager
tier: L
gate: G5
gate_status: APPROVED
approved_by: human
base_sha: f78f764
last_reviewed_sha: f78f764
---
# Changelist (CL): Workflow Manager CRUD & Deterministic Lifecycle Service

- **Author**: Thor (L4) | **Trace**: `G0 ✅ | G1 ✅ | G2 ✅ | G3.1..G3.4 ✅ | G4 ✅`
- **Reviews**: Loki (L5): `LGTM (SDE3)` | Odin (L6+): `LGTM (Staff)` | **G5 Human**: `PENDING`

## 1. Summary & File Map
- **What & Why**: Delivers owner-scoped Workflow Manager CRUD (`/api/v1/workflows`) and deterministic time-window lifecycle evaluation (`SCHEDULED | STARTED[FIRST_HALF|SECOND_HALF] | ENDED`, explicit `start`/`end` transitions, `@Version` optimistic locking, ESR MongoDB indexes, bounded Caffeine snapshot cache `workflowById`, Micrometer `workflow.transitions.total` counter, OpenAPI 3.1 spec, and 17 Bruno regression scenarios) with zero breaking changes to existing contracts or `LoginResponse`.

| Category | File | Action | Purpose |
| :--- | :--- | :-: | :--- |
| Config | `src/main/java/com/example/app/common/config/TimeConfig.java` | `NEW` | Injectable UTC `Clock` bean |
| Config | `src/main/java/com/example/app/common/cache/CacheSpec.java` | `MOD` | Add `WORKFLOW_BY_ID` (`max=10_000`, `TTL=30s`) |
| Error/i18n | `src/main/java/com/example/app/exception/constant/ErrorType.java` | `MOD` | Add `INVALID_STATE_TRANSITION(409, "E0041")` |
| Error/i18n | `src/main/resources/messages/message.yml` | `MOD` | Add `INVALID_STATE_TRANSITION` message |
| Indexes | `src/main/resources/config/index-config.yml` | `MOD` | Add 4 ESR/unique/partial indexes on `workflows` |
| Domain | `src/main/java/com/example/app/workflow/domain/{WorkflowState,WorkflowSubstate,WorkflowStateEvaluation,WorkflowSnapshot,WorkflowStateEvaluator}.java` | `NEW` | Pure deterministic state/midpoint derivation engine |
| Persistence | `src/main/java/com/example/app/workflow/model/entity/WorkflowEntity.java`, `repository/WorkflowRepository.java`, `mapper/WorkflowMapper.java` | `NEW` | MongoDB `@Document("workflows")` (`@Base32IdGen`, `@Version`), repository, MapStruct mapper |
| DTOs | `src/main/java/com/example/app/workflow/model/{request/CreateWorkflowRequest,request/UpdateWorkflowRequest,response/WorkflowResponse,response/WorkflowPageResponse}.java` | `NEW` | Immutable validated request/response records |
| Service/Cache | `src/main/java/com/example/app/workflow/service/{WorkflowSnapshotStore,WorkflowService,impl/WorkflowServiceImpl}.java` | `NEW` | Caffeine cache boundary, CRUD, state-filtered pagination, `start`/`end` transitions + metrics |
| Controller | `src/main/java/com/example/app/workflow/controller/WorkflowController.java` | `NEW` | 7 REST endpoints under `/api/v1/workflows` (zero Swagger annotations) |
| API Spec | `src/main/resources/api-docs/workflow-api.json`, `openapi.json`, `config/springdoc-config.yml` | `NEW/MOD` | Static OpenAPI 3.1.0 spec + unified catalog merge + Swagger UI registration |
| Tests | `src/test/java/com/example/app/workflow/{domain/WorkflowStateEvaluatorTest,repository/WorkflowRepositoryIndexTest,service/WorkflowServiceTest,service/WorkflowTransitionTest,controller/WorkflowControllerIT,controller/WorkflowOpenApiTest}.java` | `NEW` | Unit, BVA, BOLA, Testcontainers index/cache, transition/metric, and OpenAPI tests |
| Existing Tests | `src/test/java/com/example/app/common/mongo/MongoIndexInitializerIntegrationTest.java`, `application/controller/OpenApiIntegrationTest.java` | `MOD` | Updated expected index count (`5 -> 9`) and Swagger URL count (`3 -> 4`) |
| Bruno E2E | `bruno/regression-test/workflow/{folder.bru,01..17-*.bru}`, `auth/46-openapi-swagger-config-public-ok.bru` | `NEW/MOD` | 17 workflow E2E scenarios (`bru.setVar` only) + 4th Swagger URL assertion |

## 2. Deterministic Proof (`run-e2e-flow.sh --design-dir docs/design/workflow-manager`)
| Gate | Command / Check | Result |
| :--- | :--- | :-: |
| Hygiene / Scope | `git status` + tracked `bruno/environments/*.bru` clean | **PASS** |
| Format / Lint | `./gradlew spotlessCheck` + `DiffLint` (0 hazards / 978 added lines) | **PASS** |
| Tests & Coverage | `./gradlew test jacocoTestReport jacocoTestCoverageVerification` | **PASS — 96.24% (1177/1223) >= 95%** |
| API Spec & Parity | 4 JSON valid, 0 dup keys, `ctrl=18 == api_spec=18`, `openapi paths=13` | **PASS** |
| Bruno CI (`ci`) | `./regression.sh ci` (ephemeral MongoDB + app + full regression-test) | **PASS** |
| Local Deploy + Bruno (`deploy`) | Full-stack DEV deploy (`0.0.1-SNAPSHOT`) + `./regression.sh deploy` + clean teardown | **PASS** |

## 3. Risk, Compat, Rollback & CVE Check
- **Backward Compatibility**: 100% additive (`workflows` collection, `/api/v1/workflows` endpoints, `E0041` error enum, `workflowById` cache). Zero changes to `LoginResponse`, existing Auth/Account APIs, or JWT structure.
- **Security & Observability**: Fail-closed JWT auth (`AuthConfig`), owner/admin BOLA (`IdentityContextUtils.requireSelfOrAdmin`), CRLF-safe logging (`sanitizeForLog`), low-cardinality Micrometer counter (`workflow.transitions.total{action,outcome}`), Swagger disabled in prod (`application-prod.yml`). Zero new third-party dependencies (0 new CVEs).
- **Rollback Plan**: Revert branch commit(s) and redeploy. Existing collections/endpoints remain untouched; additive `workflows` collection/indexes can be dropped cleanly if needed.

## 4. Review Log (`G4` Escalations / Waivers / Resolved Blockers)
- **Loki (L5)**: `LGTM (SDE3)` — 0 `[BLOCKER]`s.
- **Odin (L6+)**: `LGTM (Staff)` — 0 `[BLOCKER]`s.
- **Waivers / Deferred `[SUGGESTION]`/`[NIT]`**: None blocking. Script bug `.agents/scripts/verify-gates.sh:491` (bash 3.2 `local` unbound variable) logged for Janus at `G8`.

## 5. Proposed Git Plan (For Gate G6 Preview — Not Executed)
- **Branch**: `feature/workflow-manager`
- **Commits**:
  1. `feat(workflow): add workflow state engine, entity, ESR indexes, and snapshot cache`
  2. `feat(workflow): add owner-scoped CRUD API, lifecycle transitions, OpenAPI 3.1 spec, and Bruno E2E`
  3. `docs(workflow): add HLD, ADRs, LLD, contract ledger, dev plan, and changelist`

## 6. Gate G5 Sign-Off
- [ ] `gate_status: APPROVED` — Next: `G6` (branch + exact staged files + commits) -> `G7` (`git push`)
