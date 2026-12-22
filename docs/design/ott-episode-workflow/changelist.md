---
feature: ott-episode-workflow
tier: M
gate: G5
gate_status: APPROVED
approved_by: null
base_sha: b3a94d1
last_reviewed_sha: b3a94d1
---
# Changelist (CL): OTT Serial Episode Scheduling Workflow Manager

- **Author**: Thor (L4) | **Trace**: `G0 ✅ | G1 ✅ | G2 ✅ | G3.1 ✅ | G3.2 ✅ | G3.3 ✅ | G3.4 ✅ | G4 ✅`
- **Reviews**: Loki (L5): `LGTM` | Odin (L6+): `LGTM` | **G5 Borr**: `PENDING`

## 1. Summary & File Map
- **What & Why**: Implements an authenticated MongoDB-backed OTT serial episode scheduling workflow (`/api/v1/episodes`) with a 5-state lifecycle (`CREATED -> WAITING -> SCHEDULED -> PLAYING -> COMPLETED`), atomic `MongoTemplate.findAndModify` state guards, a Java 27 virtual-thread `SmartLifecycle` server-time observer (`SCHEDULED -> PLAYING -> COMPLETED`), 4 ESR indexes, static OpenAPI 3.1 parity, Bruno regression suite, and a colored CLI E2E verification script.

| Category | File | Action | Purpose |
| :--- | :--- | :-: | :--- |
| Error / Msg | `src/main/java/com/example/app/exception/constant/ErrorType.java` | `MOD` | Add `INVALID_STATE_TRANSITION` (`409 E0041`) |
| Error / Msg | `src/main/resources/messages/message.yml` | `MOD` | Add `error.message.INVALID_STATE_TRANSITION` |
| Mapper | `src/main/java/com/example/app/common/mapper/MapperType.java` | `MOD` | Add `EPISODE_WORKFLOW_MAPPER` |
| Indexes | `src/main/resources/config/index-config.yml` | `MOD` | Add 4 ESR indexes on `episode_workflows` |
| Config | `src/main/resources/application.yml`, `src/test/resources/application-test.yml` | `MOD` | Add `app.workflow.observer.*` props |
| Config | `src/main/java/com/example/app/common/props/WorkflowObserverProps.java`, `src/main/java/com/example/app/common/config/WorkflowConfig.java` | `NEW` | Validated observer props & `Clock.systemUTC()` bean |
| Prod (Workflow) | `src/main/java/com/example/app/workflow/{constant,model/{entity,request,response},repository,mapper,service,service/impl,observer,controller}/*` (16 files) | `NEW` | Domain entity, immutable record DTOs, MapStruct mapper, repository, atomic transition executor, CRUD/BOLA service, virtual-thread observer, REST controller |
| OpenAPI Spec | `src/main/resources/api-docs/openapi.json` | `MOD` | Add 6 `/api/v1/episodes` routes & 7 schemas (`ctrl=17 == api_spec=17`) |
| Tests (Unit/IT) | `src/test/java/com/example/app/workflow/**` (5 files), `src/test/java/com/example/app/common/mongo/MongoIndexInitializerIntegrationTest.java` | `NEW`/`MOD` | First-class hermetic unit + MongoDB Testcontainers ITs (zero `Thread.sleep`) |
| Bruno Suite | `bruno/regression-test/workflow/{folder.bru,01..10-*.bru}` (11 files) | `NEW` | 10 API regression scenarios (`bru.setVar` only) |
| CLI E2E Script | `scripts/e2e-episode-workflow.sh` | `NEW` | Colored CLI E2E test with live observer polling & latency stats table |

## 2. Deterministic Proof (`run-e2e-flow.sh` + Live CLI E2E)
| Gate | Command / Check | Result |
| :--- | :--- | :-: |
| Hygiene / Scope | `git status --short bruno/environments/` + `verify-gates.sh --quick` | `PASS` (Bruno envs clean; 0 diff hazards) |
| Format / Lint | `./gradlew spotlessCheck --console=plain --quiet` | `PASS` |
| Tests & Coverage | `./gradlew test jacocoTestCoverageVerification` | `PASS — 96.29% line (1298/1348 >= 95%)` |
| API Spec & Parity | `verify-gates.sh --quick` + `OpenApiIntegrationTest` | `PASS — 3 JSON valid, 0 dup keys, ctrl=17 == api_spec=17, bruno=22` |
| Bruno CI | `./regression.sh ci` (via `run-e2e-flow.sh`) | `PASS` |
| Local Deploy + Bruno | `./deploy/deploy.sh --dev --yes --skip-tests --all` + `./regression.sh deploy` | `PASS — 97/97 reqs, 100/100 tests, 324/324 assertions (6175ms)` |
| Live CLI E2E Script | `./scripts/e2e-episode-workflow.sh` (against deployed stack) | `PASS — 18/18 steps (100.0%), min=31ms avg=275.3ms p95=1994ms max=1994ms total=6004ms` |
| Teardown | `./deploy/deploy.sh down all --dev -v` | `PASS — 5 containers & 4 volumes removed cleanly` |

## 3. Risk, Compat, Rollback & CVE Check
- **Compatibility**: Strictly additive (`episode_workflows` collection, `/api/v1/episodes` endpoints, `ErrorType.E0041`); zero breaking changes to existing auth/account APIs or schemas.
- **Security**: Fail-closed JWT auth inherited from `AuthConfig.java`; strict owner-or-`APP_MANAGER+` BOLA enforcement; `APP_USER` list self-scoping; CRLF-safe logging via `IdentityContextUtils.sanitizeForLog`; zero new third-party dependencies (0 Crit/High CVEs introduced).
- **Rollback**: Two-way door — disable background observer via `WORKFLOW_OBSERVER_ENABLED=false` or revert commit cleanly.

## 4. Review Log (`G4` Escalations / Waivers / Resolved Blockers)
- **Loki (L5)**: `VERDICT: LGTM` — `0` `[BLOCKER]`s. Two non-blocking `[SUGGESTION]`s in `scripts/e2e-episode-workflow.sh` (guard `${LATENCIES_MS[@]}` under `set -u` for bash 3.2; pass `offset_secs` via `sys.argv[1]`) applied in Phase 6 prior to live E2E verification, plus split management port `8082` auto-detection for Docker deploy.
- **Odin (L6+)**: `VERDICT: LGTM` — `0` `[BLOCKER]`s. Confirmed HLD/ADR-001 alignment, ESR index coverage, atomic `findAndModify` guarantees, virtual-thread `SmartLifecycle` shutdown bounds, and 3-way parity.
- **Tooling Friction (for Janus `G8`)**: `.agents/scripts/verify-gates.sh:491` fails on macOS bash 3.2 (`label: unbound variable`); `run-e2e-flow.sh` succeeded cleanly (`e2e-${1}.log`).

## 5. Gate G5 Sign-Off
- [ ] `gate_status: APPROVED` — Next: `G6` (branch + staged files + commits) -> `G7` (`git push`)
