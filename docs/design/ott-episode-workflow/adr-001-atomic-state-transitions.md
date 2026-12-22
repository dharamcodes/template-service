---
feature: ott-episode-workflow
adr: 001
gate: G1
gate_status: APPROVED
approved_by: null
---
# ADR-001: Java 27 Virtual-Thread Observer + Atomic MongoDB `findAndModify` for Episode Execution

- **Owner**: Odin (L6+) | **Reversibility**: `TWO-WAY DOOR` | **Date**: `2026-12-22` | **HLD**: [hld.md](hld.md)
- **Context & Drivers**: `REQ-2` (revised at `G1`) requires CRUD-driven progression up to `SCHEDULED` (`POST` -> `CREATED`, `PUT` -> `WAITING`/`SCHEDULED`) and automatic time-based execution (`SCHEDULED -> PLAYING` at `now >= scheduledAt`, `PLAYING -> COMPLETED` at `now >= scheduledAt + durationSeconds`) via Java 27 virtual threads, with zero Redis/distributed locks, restart recovery, reschedule/delete safety, and fast hermetic unit tests (`>= 95%` coverage, zero `Thread.sleep`).

| Option | Summary | Complexity | Perf/Scale | Security/CVE | Rollback | Verdict |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **1** | DB-backed Java 27 virtual-thread `SmartLifecycle` observer (`Clock` + `pollIntervalMillis` + precomputed `endsAt`) executing atomic `MongoTemplate.findAndModify` | Low | O(log N) ESR index queries + bounded virtual-thread fan-out | Zero new deps; atomic predicates prevent stale races | Trivial (`enabled=false` kill-switch) | **Chosen** |
| **2** | One long-lived virtual thread per episode calling `Thread.sleep(until scheduledAt)` | Medium | Holds memory/handles for 100k+ future episodes; fragile cancel/reschedule map | Zero new deps | Medium | Rejected |
| **3** | External scheduler / distributed lock (Quartz / Redis) | High | Extra infra & network hops | New attack surface/deps | Medium | Rejected |

- **Decision & Rationale**: Adopt Option 1. Persist precomputed `endsAt = scheduledAt.plusSeconds(durationSeconds)` on `EpisodeWorkflowEntity` so MongoDB ESR indexes (`{state:1, scheduledAt:1}` and `{state:1, endsAt:1}`) locate due episodes in O(log N). A `SmartLifecycle`-managed Java 27 virtual thread wakes every `pollIntervalMillis` (default `250ms`) or on schedule signal and calls `processDueTransitions()`, which dispatches due updates on virtual threads using atomic `MongoTemplate.findAndModify`:
  - `SCHEDULED -> PLAYING`: predicate `{ episodeId, state: SCHEDULED, scheduledAt: { $lte: now } }`, `$set { state: PLAYING, stateUpdatedAt: now, updatedAt: now, updatedBy: "system:workflow-observer" }`, `$inc { version: 1 }`, `$push { transitionHistory: ... }`.
  - `PLAYING -> COMPLETED`: predicate `{ episodeId, state: PLAYING, endsAt: { $lte: now } }`, same atomic audit/version update.
  - Reschedules (`PUT`) and `DELETE` require zero in-memory timer cancellation coordination: if `scheduledAt` moves into the future or the doc is deleted, the atomic predicate safely matches 0 docs. Startup recovery is automatic on the first tick.
- **Consequences & Mitigations**:
  - `+` Zero `Thread.sleep` in unit tests: inject `Clock` and invoke `processDueTransitions()` directly with `app.workflow.observer.enabled=false`.
  - `+` Restart-safe, multi-instance-safe (idempotent atomic predicates), and cleanly stops within `spring.lifecycle.timeout-per-shutdown-phase: 30s` (`application.yml:17`).
  - `-` `MongoTemplate.findAndModify` bypasses Spring Data auditing callbacks -> mitigate with a dedicated tested `EpisodeWorkflowTransitionExecutor` helper asserting `updatedAt`, `updatedBy`, `version`, and `transitionHistory` updates.
  - `-` Sub-second accuracy bounded by `pollIntervalMillis` (`250ms` default) -> acceptable for OTT episode scheduling and 2–3s E2E CLI playback verification.
- **G1 Approval**: `[ ] PENDING`
