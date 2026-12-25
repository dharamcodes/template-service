# Code Review Guide & Severity Rubric Manual

Defines engineering code review standards for **Thor (CL author)**, **Loki (SDE3 L5 reviewer)**, **Odin (Staff L6+ reviewer)**, and **Borr (The Creator of All) Gate 3 (Borr CL Approval)**.

---

## 1. The Standard of Code Review
1. **Continuous Code Health Over Perfection**: The primary goal of code review is ensuring overall codebase health **steadily improves over time**. Approve (`LGTM`) a Changelist once it definitely improves code health and meets every HLD/LLD invariant and quality gate—there is no "perfect" code, only better code.
2. **Hierarchy of Authority**:
   - **Level 1 (Non-Negotiable)**: Build/formatter/linter compliance, security/BOLA invariants, `>= 95%` test coverage gate, full Bruno regression pass, and Borr-approved HLD/LLD contracts.
   - **Level 2 (Engineering Facts)**: Measurable correctness, concurrency safety, query/index efficiency, memory bounds, Clean Code readability, and backward compatibility.
   - **Level 3 (Personal Preference)**: Subjective style alternatives with equal clarity and performance. Never block a CL on Level 3; at most mark as `[NIT]`.

---

## 2. Author CL Hygiene (Thor — Before Submitting to Loki & Odin)
1. **Small, Cohesive Changelists**: Deliver focused, vertical features from `development-plan.md`; never mix unrelated refactors with behavioral changes.
2. **Self-Review Before Escalation**: Inspect the full `git diff` for locked pattern fidelity (`contract-ledger.md`), Clean Code minimalism (zero single-impl `IFoo`/`FooImpl` ceremony or dead/pass-through boilerplate), edge cases, missing tests, unused packages/deps, and tracked env file cleanliness.
3. **Complete Changelist Package (`changelist.md`)**: Include file-by-file map, HLD/LLD traceability, exact `>= 95%` coverage report, Bruno pass metrics, and rollback notes so reviewers and Borr can audit efficiently.

---

## 3. What to Look For in Code Review (Dual Pass)

### Pass 1 — Loki (SDE3 L5): LLD Fidelity, Clean Code & Test Rigor
- **LLD & Feature Scope**: Routes, DTOs, validation bounds, error codes, and slice boundaries match `lld.md` and `development-plan.md` with zero speculative packages or dead code.
- **Functionality & Concurrency**: Edge cases handled cleanly; stateless singletons; race-safe writes backed by unique DB indexes (`409` on `DuplicateKeyException`); idempotent retries.
- **Design Pattern & Minimalism Fidelity**: Every pattern matches `lld.md` and `contract-ledger.md` (`Direct SOLID Service` by default); flag unapproved pattern invention, single-impl `IFoo`/`FooImpl` ceremony, pass-through wrappers, or dead boilerplate as `[BLOCKER]`.
- **Complexity & Clean Code**: Small single-purpose methods (`<= 30` lines), guard clauses (`<= 2` nesting), SOLID modularity, immutable DTOs, defensive collection copies, strict mappers. *"Too complex"* means either hard to understand quickly or over-engineered beyond HLD Goals.
- **Query Performance & Security**: Every query backed by an ESR-aligned index (zero N+1, clamped pagination `1..100`); fail-closed auth & BOLA isolation; parameterized queries; CRLF-sanitized logs (zero secrets/PII).
- **Tests (`>= 95%`) & Complete Bruno Suite**: FIRST hermetic Unit + Integration tests with deep behavioral assertions (will actually fail if logic breaks); BVA + negative + BOLA coverage; all Bruno scenarios green without mutating tracked environment files.
- **Naming, Comments & Style**: Intention-revealing names, "why"-only comments, 100% automated formatter/linter compliance.

### Pass 2 — Odin (Staff L6+): HLD, ADRs, Pattern Fitness & Architectural Sign-Off
- **System Architecture & DDD**: Respects bounded contexts, Aggregate Root ownership, unidirectional layering, and explicit Non-Goals (YAGNI).
- **Architectural Pattern Fitness & Zero Drift**: Implementation honors `contract-ledger.md` `Approved Patterns & Bounds` with zero unapproved pattern drift, leaky cross-module abstractions, or `< 2`-variant speculative over-engineering (`[BLOCKER]`).
- **3-Way Contract Parity**: Exact alignment across Production Code, API Specs (e.g., static OpenAPI JSON), and Bruno suites.
- **Backward Compatibility & Rollback**: Expand-contract wire, schema, and index evolution; safe release rollback without data corruption.
- **Reliability, SLOs & Supply Chain**: Latency/memory/timeout budgets, health probes & low-cardinality metrics intact, STRIDE threat mitigations in place, zero Critical/High CVEs, and Loki's `LGTM`.

---

## 4. Writing Constructive, Actionable Review Comments
Critique the **code**, never the author. Acknowledge strong engineering choices as well as defects. Every comment MUST use:

```text
[BLOCKER | SUGGESTION | NIT] path/to/File.ext:L42-L55 — <Concise Issue Title>
Why: <Concrete defect, invariant breach, Clean Code smell, or operational risk>
Fix: <Specific, actionable remediation>
```

- **`[BLOCKER]`**: Must be resolved, re-tested, and re-verified before `LGTM`.
- **`[SUGGESTION]`**: Concrete clarity or maintainability improvement backed by engineering reasoning.
- **`[NIT]`**: Optional minor polish (`Nit:`); never blocks `LGTM`.

---

## 5. Escalation to Borr Gate 3 (Borr CL Review & Approval)
Once **both** Loki and Odin record `LGTM` with zero open `[BLOCKER]` items, Thor updates `docs/design/<feature-slug>/changelist.md` with both verdicts, resolved review log, diff stats, and verification evidence, and **pauses for explicit Borr Gate 3 approval** before creating the Git branch.
