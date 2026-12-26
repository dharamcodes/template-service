# Clean Code & Coding Standards Reference Manual

Distills disciplined style guides, Clean Code principles, and production software engineering practices into concrete rules for **Thor (implementation)**, **Loki (LLD & review)**, and **Odin (Staff review)**.

---

## 1. Universal Clean Code & Engineering Standards

### 1.1 Automated Formatting Is Law
- Never debate whitespace, brace style, or import ordering manually. Always run and pass the repository's configured formatter and linter (e.g., Spotless or the project's active style checker).

### 1.2 Meaningful Names & Self-Documenting Code
- Optimize code for **future readers**, not for typing speed.
- Use clear domain nouns for types (`AccountResponse`, `PasswordResetToken`) and action verbs for methods (`deactivateAccount`, `validateToken`).
- Encode units in numeric names (`timeoutMillis`, `expirationMinutes`, `maxPayloadBytes`).
- Ban cryptic abbreviations (`usr`, `mgr`, `val1`, `proc`) and boolean flag parameters that overload a method with unrelated behaviors.

### 1.3 Cohesion, Small Functions & Shallow Control Flow
- **Single Responsibility & Single Level of Abstraction**: Keep functions short and focused (`<= 30` lines guideline); extract intention-revealing helpers whenever orchestration mixes with low-level transformation.
- **Guard Clauses Over Deep Nesting**: Validate preconditions and fail fast at method entry; keep nesting depth `<= 2`.
- **Boy Scout Rule (Scoped)**: Leave modified files cleaner than found, without polluting a feature CL with unrelated sweeping refactors.
- **Comments Explain *Why*, Never *What***: Delete commented-out code and obvious comments; document non-obvious invariants, concurrency assumptions, or protocol constraints.

### 1.4 SOLID, Immutability & Boundary Safety
- Depend on narrow interfaces, prefer composition over inheritance, and inject all dependencies via constructors (`private final`).
- Make all DTOs, events, and composite keys **immutable**.
- Return defensive copies or unmodifiable views across module boundaries; **never** return `null` collections (return empty immutable collections instead).

#### 1.4.1 Pragmatic Design Patterns & Anti-Sloppiness (Minimal Code)
- **Default-to-Simplicity (`Direct SOLID Service`)**: Use a thin ingress controller/handler + stateless `private final` constructor-injected service + immutable `record` DTOs + compile-time mapper/repository by default. Introduce an explicit GoF/enterprise pattern (`Strategy`, `Factory`, `Record/Builder`, `Adapter`, `Decorator`, `Template Method`, `Repository/Specification`, `Observer/Domain Event` — see `.agents/skills/common/design-patterns/SKILL.md`) **only** when a concrete trigger exists **today** (`>= 2` active variants, external SDK/wire mismatch, or composable cross-cutting concern) and is locked in `lld.md` / `contract-ledger.md`.
- **Zero Speculative Ceremony & Dead Boilerplate**: Ban single-impl `IFoo`/`FooImpl` pairs without an external/architectural inversion port, builders on `1..3`-field `record`s, inheritance `> 1` level, pass-through delegate wrappers, unused helpers/params/imports, and commented-out code.
- **Smallest Readable Diff**: Implement locked contracts with minimal surface area (`<= 30`-line functions, `<= 2` nesting via guard clauses, exhaustive `enum switch` without catch-all `default`).

### 1.5 Typed Error Handling & Zero Silent Failures
- Never swallow exceptions or write empty `catch` blocks.
- Throw typed domain/server exceptions translated at a single ingress boundary into the repository's canonical error envelope and externalized message catalog.

### 1.6 Concurrency, Persistence & Performance Discipline
- Service/handler singletons MUST be **stateless** (zero mutable request-scoped instance fields).
- Enforce uniqueness atomically in the database via declarative unique indexes/constraints and translate collision exceptions (`DuplicateKeyException`) into `409 Conflict`—never rely exclusively on check-then-act (`TOCTOU`).
- Eliminate N+1 queries (use batch reads/writes), clamp pagination (`page >= 0`, `1 <= size <= 100`), cap incoming collections and caches (`maximumSize` + TTL), and back every query with an **ESR-aligned index** (Equality -> Sort -> Range).

### 1.7 Security (OWASP / CWE Top 25) & Observability
- Fail closed on missing/invalid authentication; enforce owner/admin BOLA checks on every tenant resource route.
- Use parameterized queries exclusively; disallow polymorphic deserialization.
- Strip CR/LF and control characters from untrusted values before logging; never log secrets, JWTs, passwords, or raw PII.
- Use low-cardinality metric tags and propagate correlation IDs cleanly.

### 1.8 FIRST Hermetic Testing (`>= 95%` Coverage Gate)
- **Fast, Isolated, Repeatable, Self-Validating, Timely**: Zero `Thread.sleep`, zero live external dependencies, zero order-dependent shared state.
- Assert observable behavior, persisted DB state, and exact error enums—never brittle internal helper call order.
- Cover happy paths, Boundary Value Analysis (`null`, blank, `min-1`, `min`, `max`, `max+1`), BOLA/auth failures, unique-key races, and full Bruno API scenarios.

---

## 2. Java & Spring Boot Conventions
*(For other host languages, discover and enforce that repository's style guide & formatter via `project-context`, adding a dedicated language section only when needed.)*

- **Formatting**: Enforce the project's configured Spotless/formatter rules strictly, with zero unused or wildcard imports.
- **Modern Java Idioms**:
  - Immutable `record`s for all request/response DTOs and value objects.
  - Exhaustive `switch` expressions on enums **without** catch-all `default` branches so adding an enum constant fails compilation until handled.
  - `Optional<T>` strictly as single-value return types (never fields or parameters); prefer `.orElseThrow(() -> new AppException(...))`.
  - Explicit `ZoneOffset.UTC` / `ZoneId` for dates/times and `Locale.ROOT` for programmatic case normalization.
  - Constructor injection (`@RequiredArgsConstructor` + `private final`) exclusively; zero `@Autowired` field injection.
- **Layering & Mapping**:
  - Thin `@RestController` ingress (binding + `@Valid` + single service delegation; zero Swagger annotations when static OpenAPI JSON is configured).
  - Strict compile-time MapStruct mappers (`unmappedTargetPolicy = ReportingPolicy.ERROR`); ignore `id` and audit fields on update merges.
- **Verification**: JUnit 5 + Mockito + AssertJ + Testcontainers + JaCoCo `>= 95%` coverage gate + Bruno E2E regression.
