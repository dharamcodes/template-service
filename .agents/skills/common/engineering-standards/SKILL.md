---
name: engineering-standards
description: >-
  Canonical Clean Code structural bounds, immutability, concurrency, ESR indexing,
  OWASP/STRIDE security, observability, and FIRST testing (>=95%) standards.
---

# Common: Engineering, Security & Testing Standards

Pattern selection matrix, `Direct SOLID Service` default & `IFoo`/`FooImpl` anti-ceremony rules: [design-patterns/SKILL.md](../design-patterns/SKILL.md) · Deep Java/Spring examples (on-demand): [coding-standards.md](../../../references/coding-standards.md).

- **Clean Code & Structural Bounds**: Scoped Boy Scout Rule (minimal diff surface, zero drive-by refactors); methods `<= 30` lines (single responsibility); guard clauses (`<= 2` nesting); no boolean flag params; domain names with units (`timeoutMillis`) and `is`/`has`/`can`/`should` predicates; "why"-only comments; `private final` constructor DI, narrow ports, composition over inheritance, zero unused helpers/imports/dead code.
- **Immutability & Error Mapping**: Immutable `record` DTOs, `List.copyOf`/`Map.copyOf` returns (never `null` collections); ingress bean validation (`@Valid`, `@Size`, `@Min`, `@Max`, `@Pattern`); normalize (`trim`, `Locale.ROOT`, `ZoneOffset.UTC`); exhaustive `enum switch` (no catch-all `default`); return-only `Optional`; central typed exception mapping (zero swallowed catches); MapStruct `ReportingPolicy.ERROR` ignoring `id`/audit on updates.
- **Concurrency, Perf & Data**: Stateless singletons; idempotent writes via DB unique indexes -> `409` (`DuplicateKeyException`), never racy `exists`-then-`insert` (`TOCTOU`); ESR indexes (Equality -> Sort -> Range), zero N+1 (batch `saveAll`); clamped paging (`page >= 0`, `1 <= size <= 100`); bounded caches (`maximumSize` + TTL); explicit timeouts/retries with jitter.
- **Security (OWASP / STRIDE) & Observability**: Fail-closed auth (**S**: JWT/revocation), bounds/immutability (**T**), actor/time audit + CRLF-safe logs with zero secrets/PII (**R**), BOLA/RBAC + prod docs off (**I**/**E**), rate limits + payload caps (**D**); parameterized queries; no polymorphic deser; low-cardinality metrics + trace IDs; CVE SLA (`Crit < 24h`, `High < 72h`).
- **FIRST Hermetic Tests (`>= 95%` Gate)**: Fast, isolated, repeatable (zero `Thread.sleep`/live network), self-validating AssertJ assertions covering happy path, BVA (`null`, blank, `min-1..max+1`), BOLA/RBAC, unique-key `409`, and Bruno E2E using in-memory `bru.setVar` only (never `bru.setEnvVar` or `bruno/environments/*.bru` edits).
