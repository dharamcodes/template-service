---
name: engineering-standards
description: >-
  Common merged engineering standards: Clean Code, SOLID, pragmatic design patterns,
  immutability, concurrency, ESR indexing, OWASP/STRIDE security, observability, and FIRST testing (>=95%).
---

# Common: Engineering, Security & Testing Standards

Pattern matrix & YAGNI bounds: [design-patterns/SKILL.md](../design-patterns/SKILL.md) · Deep Java/Spring examples (on-demand only): [coding-standards.md](../../../references/coding-standards.md).

- **Clean Code, SOLID & Minimalism**: Scoped Boy Scout Rule (smallest diff surface, no drive-by refactors); functions `<= 30` lines, single responsibility; guard clauses (`<= 2` nesting); no boolean flag params; domain names with units (`timeoutMillis`), `is`/`has`/`can`/`should` predicates; "why"-only comments; constructor injection (`private final`), narrow interfaces, composition over inheritance.
- **Pragmatic Patterns & Anti-Sloppiness**: Default to `Direct SOLID Service` unless a concrete trigger is locked in `contract-ledger.md` ([design-patterns/SKILL.md](../design-patterns/SKILL.md)); ban single-impl `IFoo`/`FooImpl` speculative interfaces, pass-through delegate wrappers, unused helpers/imports, and dead/commented-out boilerplate.
- **Immutability & Errors**: Immutable DTOs (`record`), defensive unmodifiable returns (`List.copyOf`), never return `null` collections; validate ingress (`@Valid`, `@Size`, `@Min`, `@Max`, `@Pattern`); normalize (`trim`, `Locale.ROOT`, `ZoneOffset.UTC`); exhaustive enum `switch`; `Optional` return-only; typed exceptions mapped centrally (zero swallowed catches); MapStruct `ReportingPolicy.ERROR` ignoring `id`/audit on updates.
- **Concurrency, Perf & Data**: Stateless singletons; idempotent writes via DB unique indexes -> `409` (`DuplicateKeyException`), never racy `exists`-then-`insert` (`TOCTOU`); ESR-aligned indexes (Equality -> Sort -> Range), zero N+1 (batch `saveAll`); pagination clamped (`page >= 0`, `1 <= size <= 100`); bounded collections & caches (`maximumSize` + TTL); explicit timeouts/retries with jitter.
- **Security (OWASP / STRIDE) & Observability**: Fail-closed auth (**S**poofing: JWT/revocation), bounds/immutability (**T**ampering), audit actor/time + CRLF-safe logs with zero secrets/PII (**R**epudiation), tenant BOLA/RBAC + prod docs off (**I**nfo Disclosure / **E**levation), rate limits + bounded payloads (**D**oS); parameterized queries; no polymorphic deser; low-cardinality metrics + trace/correlation IDs; CVE SLA (`Crit < 24h`, `High < 72h`).
- **FIRST Hermetic Tests (`>= 95%` Gate)**: Fast, isolated, repeatable (zero `Thread.sleep`/live network), self-validating (AssertJ state/error enums). Cover happy path, BVA (`null`, blank, `min-1`, `min`, `max`, `max+1`), BOLA/RBAC, unique-key `409`, and Bruno E2E using in-memory `bru.setVar` only (never `bru.setEnvVar` or tracked env mutation).
