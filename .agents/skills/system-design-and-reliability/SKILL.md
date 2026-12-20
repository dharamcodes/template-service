---
name: system-design-and-reliability
description: >-
  Compact principal system design, SRE SLOs, STRIDE threat model, FMEA, CVE SLA,
  and PRR checklist for Odin (L6+) and Loki (L5).
---

# System Design, SRE & PRR Checklist

- **Framing & Doors**: Working Backwards (outcome -> minimal design); explicit **Non-Goals (YAGNI)**; label decisions **One-Way Door** (irreversible/breaking -> deep ADR + expand-contract + human sign-off) vs **Two-Way Door** (reversible -> concise rationale).
- **Capacity & SLOs**: Estimate avg/peak QPS, payload bytes, 12–24 mo storage + index RAM, connection pool limits; break down `P95`/`P99` latency budget (auth, validation, DB IXSCAN, RPC timeouts, serialization); define SLIs/SLOs/error budget & 4 Golden Signals alerts (Latency, Traffic, Errors, Saturation).
- **Resilience & Migrations**: FMEA per dependency (failure mode, blast radius, detection, timeout/retry+jitter/circuit-breaker mitigation, recovery SOP); idempotent writes (natural key, idempotency key, or unique index -> `409`); **expand-contract** migrations (additive -> dual -> cutover -> remove later; rollback safe).
- **STRIDE & CVEs**: **S**poofing (JWT/revocation) · **T**ampering (bounds/immutability) · **R**epudiation (audit actor/time, CRLF-safe logs) · **I**nfo Disclosure (BOLA, no PII/secrets, prod docs off) · **D**oS (rate limits, `1..100` paging, collection/cache caps) · **E**levation (vertical RBAC, no self-escalation). CVE SLA: `Critical < 24h`, `High < 72h`, `Moderate` current sprint.
- **PRR Gate**: Probes + graceful shutdown · Low-cardinality metrics + trace/correlation IDs · Verified backward-compatible rollback · Zero speculative packages/flags/unpinned CI deps.
