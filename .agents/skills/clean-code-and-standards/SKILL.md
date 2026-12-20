---
name: clean-code-and-standards
description: >-
  Compact Clean Code, SOLID, security (OWASP/CWE), performance, observability, and FIRST
  hermetic testing checklist (>= 95% gate). See references/coding-standards.md for Java details on demand.
---

# Clean Code & Standards Checklist

Deep Java/Spring examples (on-demand only): [coding-standards.md](../../references/coding-standards.md).

- **Clean Code & SOLID**: Scoped Boy Scout Rule (no drive-by refactors); functions `<= 30` lines, single responsibility & abstraction; guard clauses (`<= 2` nesting); no boolean flag params; domain names with units (`timeoutMillis`), `is`/`has`/`can`/`should` predicates; "why"-only comments; constructor injection (`private final`), narrow interfaces, composition over inheritance.
- **Immutability & Errors**: Immutable DTOs (`record`), defensive unmodifiable returns (`List.copyOf`), never return `null` collections; validate ingress (`@Valid`, `@Size`, `@Min`, `@Max`, `@Pattern`); normalize (`trim`, `Locale.ROOT`, `ZoneOffset.UTC`); exhaustive enum `switch` (no catch-all `default`); `Optional` return-only; typed exceptions mapped centrally (zero swallowed catches); MapStruct `ReportingPolicy.ERROR`, ignoring `id`/audit on updates.
- **Concurrency, Perf & Security**: Stateless singletons; DB unique indexes -> `409` (`DuplicateKeyException`), never racy `exists`-then-`insert` (`TOCTOU`); ESR-aligned indexes (Equality -> Sort -> Range), zero N+1 (batch `saveAll`), pagination clamped (`page >= 0`, `1 <= size <= 100`), bounded collections & caches (`maximumSize` + TTL); fail-closed auth + owner/admin BOLA on tenant routes; parameterized queries; no polymorphic deser; CRLF-safe logs (zero secrets/JWTs/PII); low-cardinality metrics + correlation IDs.
- **FIRST Hermetic Tests (`>= 95%` Gate)**: Fast, isolated, repeatable (zero `Thread.sleep`/live network), self-validating (AssertJ state/error enums), timely. Cover happy path, BVA (`null`, blank, `min-1`, `min`, `max`, `max+1`), BOLA/RBAC, unique-key `409`, and Bruno E2E using in-memory `bru.setVar` only (never `bru.setEnvVar` or tracked env mutation).
