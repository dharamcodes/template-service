---
name: system-design-and-reliability
description: >-
  Principal System Design, SRE Reliability, Threat Modeling, and Production Readiness Review (PRR)
  skill for Odin (Staff L6+) and Loki (SDE3 L5). Use when authoring HLDs, ADRs, LLDs,
  capacity/latency budgets, STRIDE threat models, FMEA blast-radius matrices, and CVE governance.
---

# System Design, SRE Reliability & Production Readiness (Odin & Loki)

Distills principal-level distributed systems, SRE, and resilience engineering practices into crisp, actionable architecture checklists.

---

## 1. Problem Framing & Decision Discipline
- **Working Backwards**: Start from the concrete user/caller outcome and work backward to minimal technical architecture.
- **Explicit Non-Goals (YAGNI)**: State what the design intentionally omits so reviewers and implementers never gold-plate.
- **One-Way vs Two-Way Doors (Reversibility)**:
  - **One-Way Doors** (public wire breaking changes, destructive DB migrations, core persistence/auth engine choices): Require deep ADR analysis, expand-contract migration plan, and explicit human sign-off.
  - **Two-Way Doors** (internal helper splits, reversible cache TTLs): Decide rapidly with clean modular boundaries.

---

## 2. Quantitative Capacity, Latency & SRE Budgeting
- **Back-of-the-Envelope Math**: Always estimate average/peak QPS, payload bytes, DB storage growth over 12–24 months, index memory footprint, and connection-pool saturation before finalizing design.
- **Latency Budgets**: Decompose end-to-end `P95` / `P99` targets across Auth, Validation, DB Index Scan, External RPC (with explicit connect/read timeouts), and Serialization.
- **SLIs, SLOs & Error Budgets**: Define measurable **SLIs** (good requests / valid requests, tail latency) and **SLOs** (e.g., `99.9%` availability = `43.2 min/mo` error budget) plus alert thresholds on the **4 Golden Signals** (Latency, Traffic, Errors, Saturation).

---

## 3. Resilience, FMEA & Zero-Downtime Evolution
- **Failure Mode & Effects Analysis (FMEA)**: For every dependency (DB, cache, vault, upstream HTTP, message broker), document: failure mode, blast radius, detection signal, automatic mitigation (timeouts, bounded retries with jitter, circuit breaking, graceful degradation), and recovery SOP.
- **Idempotency & Concurrency**: Every write endpoint defines exact duplicate-request semantics (natural idempotency, idempotency keys, or DB unique constraints -> `409 Conflict`).
- **Expand-Contract Migrations**: Never drop or rename an active column/field/endpoint in a single deploy. Add new fields/indexes additively -> dual-read/write if needed -> switch callers -> remove deprecated artifacts in a subsequent release so rollbacks never fail.

---

## 4. STRIDE Threat Modeling & Supply-Chain Governance
- **STRIDE Quick Audit** (on every new endpoint or data flow):
  - **S**poofing (JWT/auth verification, token revocation)
  - **T**ampering (input bounds, immutable audit fields, integrity checks)
  - **R**epudiation (structured audit timestamps/actor metadata, CRLF-safe logs)
  - **I**nformation Disclosure (BOLA/tenant isolation, zero PII/secret logging, prod docs disabled)
  - **D**enial of Service (rate limits, bounded pagination `1..100`, payload/collection caps, bounded caches)
  - **E**levation of Privilege (vertical RBAC, block self-role escalation and unauthorized state flips)
- **Zero-Tolerance CVE SLAs**: Critical (`< 24h`), High (`< 72h`), Moderate (current sprint); patch transitive CVEs surgically via BOM/constraints/resolution strategy with inline CVE rationale and full regression verification.

---

## 5. Production Readiness Review (PRR) Gate
Before shipping any major feature, confirm:
- [ ] Readiness/liveness health probes intact; graceful shutdown configured.
- [ ] Metrics & structured logs expose Golden Signals without high-cardinality label explosions.
- [ ] Rollback procedure tested/verified backward-compatible with persisted DB state and indexes.
- [ ] Zero speculative packages, dead feature flags, or unpinned CI/container dependencies.
