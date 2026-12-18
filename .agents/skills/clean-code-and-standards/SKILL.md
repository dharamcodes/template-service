---
name: clean-code-and-standards
description: >-
  Coding Standards, Clean Code, SOLID, Effective Engineering, Security (OWASP/CWE Top 25),
  Performance, Observability, and FIRST Hermetic Testing craft shared by Thor, Loki, and Odin.
  Use whenever designing interfaces, implementing code, writing tests, or reviewing code health.
---

# Clean Code & Coding Standards (Thor, Loki & Odin)

Shared engineering craft baseline grounded in [Coding Standards](../../references/coding-standards.md) and production-hardened software engineering principles.

---

## 1. Clean Code & SOLID Craft
- **Boy Scout Rule**: Leave touched files slightly cleaner than you found them (never bundle unrelated sweeping refactors into a feature CL).
- **Single Responsibility & Single Level of Abstraction**: Keep functions concise (`<= 30` lines guideline); never mix HTTP/transport parsing, domain policy, and low-level data mapping in one method.
- **Shallow Control Flow**: Validate preconditions at entry with early-return guard clauses (`<= 2` nesting levels); eliminate boolean flag parameters that split a method into two behaviors.
- **Intention-Revealing Naming**: Express domain meaning and units (`timeoutMillis`, `maxPageSize`); zero cryptic abbreviations (`usr`, `mgr`, `tmp`, `data2`); boolean predicates use `is`/`has`/`can`/`should`.
- **Comments Explain *Why*, Never *What***: Delete commented-out dead code and redundant syntactic comments; document non-obvious invariants, concurrency guarantees, and external quirks.
- **SOLID & Composition Over Inheritance**: Depend on narrow interfaces, prefer constructor injection (`private final`), and avoid deep inheritance trees or god utility classes.

---

## 2. Correctness, Immutability & Concurrency Safety
- **Immutable Data Boundaries**: Use immutable DTOs (`record`) and value objects; return defensive unmodifiable views (`List.copyOf`, `Set.copyOf`, `Collections.unmodifiable*`); never return `null` collections.
- **Fail-Fast & Typed Errors**: Validate bounds at ingress (`@Valid`, `@Size`, `@Min`, `@Max`, `@Pattern`), normalize canonical keys (`trim`, `Locale.ROOT`, `ZoneOffset.UTC`), and throw typed domain/server exceptions mapped centrally—zero swallowed exceptions or bare catch-alls.
- **Stateless Concurrency & Atomic Persistence**: Zero mutable request fields in singletons; back every uniqueness rule with a database unique index/constraint and map collision exceptions (`DuplicateKeyException`) to `409 Conflict` rather than relying on racy `exists`-then-`insert` (`TOCTOU`).

---

## 3. Performance, Security & Observability Craft
- **Query & Memory Discipline**: Back every query with an ESR-aligned index (Equality -> Sort -> Range), eliminate N+1 loops via batch queries/writes (`saveAll`), clamp pagination (`page >= 0`, `1 <= size <= 100`), and cap incoming collections and caches (`maximumSize` + TTL).
- **OWASP / CWE Top 25 Defense**: Fail-closed auth & owner/admin BOLA checks on every tenant route; parameterized queries only; strict DTO deserialization (no polymorphic typing); strip CR/LF/control chars before logging; never log secrets, JWTs, passwords, or raw PII.
- **Production Observability**: Emit structured, low-cardinality metrics/tags (never put user IDs or raw URLs in metric labels) and preserve correlation IDs across logs.

---

## 4. FIRST Hermetic Testing Craft (`>= 95%` Gate)
- **F.I.R.S.T.**: **F**ast, **I**solated (independent of execution order), **R**epeatable (zero `Thread.sleep` or live external network calls), **S**elf-validating (deep AssertJ assertions on state & error enums), **T**imely (written in the same feature slice).
- **Test Behavior, Not Implementation**: Assert observable state, persisted DB records, and canonical HTTP error envelopes—not brittle internal helper invocation order.
- **Complete Matrix**: Happy paths, Boundary Value Analysis (`null`, blank, `min-1`, `min`, `max`, `max+1`), BOLA/RBAC isolation, unique-key races, and full Bruno API scenarios.
