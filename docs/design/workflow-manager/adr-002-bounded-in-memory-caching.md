---
feature: workflow-manager
adr: 002
gate: G1
gate_status: APPROVED
approved_by: human
---
# ADR-002: Bounded Caffeine Snapshot Cache with Read-Time State Derivation

- **Owner**: Odin (L6+) | **Reversibility**: `TWO-WAY DOOR` | **Date**: `2026-12-21` | **HLD**: [hld.md](hld.md)
- **Context & Drivers**: `REQ-1`/`REQ-2` require low-latency workflow reads backed by MongoDB and an in-memory bounded cache (no Redis per G0 Non-Goals). The repo already configures Caffeine via `CacheConfig` (`src/main/java/com/example/app/common/config/CacheConfig.java:17`) and `CacheSpec` (`src/main/java/com/example/app/common/cache/CacheSpec.java:10`). Critical constraint: caching pre-computed `WorkflowResponse` DTOs would serve stale `state`/`substate` values whenever `Clock` crosses `startTime`, `midpoint`, or `endTime`.

| Option | Summary | Complexity | Perf/Scale | Security/CVE | Rollback | Verdict |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **1** | Cache immutable `WorkflowSnapshot` (persisted fields only) in Caffeine (`max=10_000`, `TTL=30s`); derive `state`/`substate` on every read; evict on write | Low (reuses `CacheSpec`) | `~6 MB` heap; `<= 15 ms` P99 hit; zero time-boundary staleness | Zero new deps; BOLA check runs outside/after cache lookup | Trivial (remove `CacheSpec` entry) | **Chosen** |
| **2** | Cache full `WorkflowResponse` DTO (including derived `state`/`substate`) | Low | Fast reads, but **incorrect** (stale states up to TTL) | Same | Trivial | Rejected |
| **3** | External Redis cluster cache | High (new infra/auth/TLS) | Multi-pod strong invalidation | New network surface & secret mgmt | Medium | Rejected (G0 Non-Goal) |

- **Decision & Rationale**: Adopt **Option 1**. Register `[NEW] CacheSpec.WORKFLOW_BY_ID("workflowById", 10_000L, Duration.ofSeconds(30), false)` in `CacheSpec.java:10`, automatically wired with `expireAfterWrite(30s)`, `maximumSize(10_000)`, and Micrometer `recordStats()` by `CacheConfig.java:27-36`. Cache only immutable persisted snapshots keyed by `identifier` on single-item reads (`GET /api/v1/workflows/{identifier}`). Ownership authorization (`IdentityContextUtils.requireSelfOrAdmin`, `IdentityContextUtils.java:93`) and `WorkflowStateEvaluator` run on every read after snapshot retrieval. All mutating operations (`PUT`, `DELETE`, `start`, `end`) evict `identifier` from `workflowById` after MongoDB persistence succeeds. Paginated list queries bypass the cache to prevent key-space explosion.
- **Consequences & Mitigations**:
  - `+` Zero new dependencies; bounded memory (`~6 MB` max); exact real-time state/substate derivation even on cache hits; Prometheus hit/eviction visibility out of the box.
  - `-` In multi-instance deployments, a mutation on Pod A can leave Pod B's cache stale for metadata or explicit `start`/`end` overrides up to `30s` -> **Mitigation**: Acceptable bounded staleness for single-service tier; two-way door allows swapping `SimpleCacheManager` (`CacheConfig.java:21`) for Redis later with zero domain/service signature changes.
- **G1 Approval**: `[ ] PENDING`
