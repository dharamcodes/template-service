---
feature: workflow-manager
adr: 001
gate: G1
gate_status: APPROVED
approved_by: human
---
# ADR-001: Derive Workflow State & Substate from Time Window and Injectable Clock

- **Owner**: Odin (L6+) | **Reversibility**: `ONE-WAY DOOR` | **Date**: `2026-12-21` | **HLD**: [hld.md](hld.md)
- **Context & Drivers**: Workflows must expose states (`SCHEDULED`, `STARTED`, `ENDED`) and `STARTED` substates (`FIRST_HALF`, `SECOND_HALF` after `midpoint = startTime + (endTime - startTime) / 2`), plus optional explicit `start`/`end` transitions (`REQ-2`). Drivers: exact millisecond accuracy at boundary crossings, zero background-job drift or distributed locking, deterministic hermetic unit tests (`>= 95%` coverage, zero `Thread.sleep`), and low MongoDB write amplification.

| Option | Summary | Complexity | Perf/Scale | Security/CVE | Rollback | Verdict |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **1** | Persist `startTime`, `endTime`, `actualStartedAt`, `actualEndedAt`; derive `state`/`substate` on read via injectable `Clock` | Low (pure function) | Zero background writes; O(1) CPU derivation | Immutable audit timestamps; no stale state tampering | Easy (additive fields) | **Chosen** |
| **2** | Persist mutable `state`/`substate` columns updated by `@Scheduled` poller / cron job | High (distributed locks, lease recovery) | High write amplification; polling lag at boundaries | Risk of split-brain duplicate transitions | Hard (data migration) | Rejected |
| **3** | Event-sourced state transitions with delayed message queue (Kafka/RabbitMQ) | Very High (new infra) | Scales well but violates YAGNI | Larger attack surface | Very Hard | Rejected |

- **Decision & Rationale**: Adopt **Option 1**. Persist only immutable/explicit timestamps (`startTime`, `endTime`, `actualStartedAt`, `actualEndedAt`) in `WorkflowEntity` (`[NEW]`) and compute `(state, substate, midpoint)` deterministically via `[NEW] WorkflowStateEvaluator` using an injectable `java.time.Clock` bean (`[NEW] TimeConfig`). Explicit `POST .../start` and `POST .../end` endpoints validate current derived state under `@Version` optimistic locking (`ExceptionAdvice.java:70-74`) and stamp `actualStartedAt` or `actualEndedAt`. This guarantees exact boundary transitions with zero background schedulers and makes boundary-value testing (`startTime - 1ms`, `startTime`, `midpoint - 1ms`, `midpoint`, `endTime`) instantaneous and deterministic.
- **Consequences & Mitigations**:
  - `+` Zero polling lag, zero cron infrastructure, zero time-boundary cache staleness (paired with ADR-002), 100% deterministic tests.
  - `-` State-filtered list queries (`GET /api/v1/workflows?state=STARTED`) must translate state into MongoDB timestamp range predicates -> **Mitigation**: Add ESR-aligned compound index `idx_workflow_owner_active_window_esr` (`{ownerUsername: 1, isActive: 1, startTime: 1, endTime: 1}`) in `src/main/resources/config/index-config.yml`.
  - `-` Minor clock skew across replicas (~tens of ms) -> **Mitigation**: Enforce NTP/chrony sync on hosts and UTC `Clock.systemUTC()`.
- **G1 Approval**: `[ ] PENDING`
