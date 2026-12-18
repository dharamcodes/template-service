# High-Level Design (HLD) — System Design Doc Standard

## [Feature / System Name]

- **Author**: Odin (Staff Software Engineer — L6+)
- **Status**: `[DRAFT — AWAITING HUMAN GATE 1 APPROVAL | APPROVED | SUPERSEDED]`
- **Date**: `[YYYY-MM-DD]`
- **Related ADRs**: `[adr-001-<slug>.md]`

---

## 1. Executive Summary & Working Backwards
- **Problem Statement**: [Exact user/business problem and why solving it now matters.]
- **Expected Outcome**: [Concrete observable impact for users/callers once shipped.]
- **Goals**: [Measurable functional and operational objectives.]
- **Non-Goals (YAGNI)**: [Explicitly out-of-scope capabilities to bound complexity.]
- **Assumptions & Open Questions for Human Review**:
  1. `[Assumption / open decision needing human confirmation at Gate 1]`

---

## 2. Domain Model & System Invariants
- **Bounded Contexts Affected**: [Map ownership across existing discovered repository modules.]
- **Aggregate Roots & Ownership**: [Primary entities/collections/tables and owning services.]
- **Non-Negotiable Invariants**:
  - `[Invariant 1: e.g., Resource key unique per owner enforced atomically in DB]`
  - `[Invariant 2: e.g., Payload, collection, and pagination limits strictly bounded]`
- **Consistency & Idempotency Model**: [Strong vs eventual consistency, natural idempotency or unique keys, duplicate-write semantics.]

---

## 3. System Architecture & Topology

### 3.1 Component Diagram
```mermaid
flowchart TD
    Client["Client / Consumer"] --> Service["Application Service"]
    Service --> Store[("Primary Data Store")]
```

### 3.2 End-to-End Business & Integration Flow
[Concise walkthrough across trust boundaries, caches, async jobs, or external dependencies.]

---

## 4. Quantitative Capacity, Latency Budget & SRE SLOs

### 4.1 Back-of-the-Envelope Estimates
- **Traffic (QPS)**: `[Average / peak read & write QPS]`
- **Storage & Index Growth (12–24 mo)**: `[Avg record bytes x projected records + index overhead]`
- **Latency Decomposition (P99 Budget)**: `[Auth Xms + Validation Xms + DB IXSCAN Xms + Serialization Xms <= Target]`
- **Hard Resource Caps**: `[Page size 1..100, collection max, cache maximumSize + TTL, HTTP timeouts]`

### 4.2 SLIs, SLOs & Error Budget
| Dimension | Target SLI / SLO | Error Budget / Alert | Architectural Control |
| :--- | :--- | :--- | :--- |
| **Availability** | `99.9%` | `43.2 min/mo` | Stateless pods, health probes, graceful degradation |
| **Latency** | Read P99 `< 100ms`, Write P99 `< 200ms` | Burn-rate alert | ESR-aligned indexes, bounded pagination, zero N+1 |
| **Security** | Zero-trust, Zero Critical/High CVEs | `0` tolerance | Fail-closed auth, BOLA checks, sanitized logs |
| **Observability** | 4 Golden Signals | Low-cardinality tags | Structured logs, Micrometer/Prometheus metrics |

---

## 5. STRIDE Security Threat Model & FMEA Blast-Radius Matrix
| Scenario / STRIDE Threat | Blast Radius | Detection Signal | Mitigation & Recovery SOP |
| :--- | :--- | :--- | :--- |
| **Spoofing / Elevation** (Forged token or role escalation) | Unauthorized access | `401`/`403` audit spike | Default-deny auth, vertical RBAC, versioned token revocation |
| **Information Disclosure** (Cross-tenant BOLA / log leak) | Tenant data exposure | `403`/`404` BOLA alerts | Owner-scoped queries, fail-closed checks, CRLF log sanitization |
| **Tampering / Concurrency** (Duplicate write race) | Duplicate/corrupt state | `DuplicateKeyException` | DB unique constraint -> canonical `409 Conflict` |
| **DoS / Dependency Failure** (Timeout or unbounded query) | Endpoint degradation | `5xx` / latency spike | Rate limits, bounded pagination/collections, strict timeouts |

---

## 6. Alternatives Considered & Trade-Offs
- **Alternative A**: `[Summary & concrete technical reason rejected]`
- **Alternative B**: `[Summary & concrete technical reason rejected]`

---

## 7. Production Readiness (PRR), Expand-Contract Rollout & Rollback
- **Backward Compatibility**: [Confirm additive REST/DB/index evolution safe across rolling deploys.]
- **Observability & Probes**: [Confirm health checks, metrics, and log correlation.]
- **Rollback Plan**: [Exact steps to revert release cleanly without data corruption.]

---

## 8. 🛑 Human Gate 1 — Design Review & Approval
- [ ] **Human Review & Approval (HLD & ADRs)**: `[PENDING | APPROVED]` — Reviewer Notes: `[...]`
