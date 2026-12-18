---
name: code-review
description: >-
  Structured Code Review skill shared by Thor (CL preparation), Loki (SDE3 LLD & Clean Code
  review), and Odin (Staff HLD & architectural sign-off), culminating in a finalized Human
  Changelist (CL) package for mandatory Human Gate 3 approval.
---

# Code Review Protocol (Thor -> Loki -> Odin -> Human)

Governs internal dual code review and human Changelist sign-off per the [Code Review Guide](../../references/code-review-guide.md).

---

## 1. Author CL Discipline (Thor — Before Requesting Review)
1. **Small, Focused CL**: Keep changes scoped tightly to the approved `development-plan.md` features; zero unrelated drive-by refactors or dirty tracked environment files.
2. **Self-Review First**: Read your full `git diff` critically for Clean Code smells, missing edge cases, log leaks, unused imports/packages, and missing tests before submitting.
3. **Generate Formal Changelist**: Author `docs/design/<feature-slug>/changelist.md` using [`cl-template.md`](../../templates/cl-template.md) containing file map, HLD/LLD traceability, exact `>= 95%` coverage numbers, Bruno pass counts, and rollback safety.

---

## 2. Review Standard & Severity Taxonomy (Loki & Odin)
- **Code Health Over Perfection**: Approve (`LGTM`) once the CL **definitely improves overall code health** and satisfies all HLD/LLD invariants and quality gates.
- **Facts Over Personal Taste**: Automated formatters/style guides, HLD/LLD contracts, and measurable correctness/performance facts always overrule personal preference.
- **Constructive Tone**: Critique the *code*, never the author; explain *why* and propose a concrete fix.
- **Mandatory Comment Format**:
  ```text
  [BLOCKER | SUGGESTION | NIT] path/to/File:L42-L55 — <Concise Issue>
  Why: <Concrete defect, invariant breach, security/perf risk, or Clean Code hazard>
  Fix: <Actionable remediation>
  ```
  - `[BLOCKER]`: Must be fixed and re-verified before `LGTM`.
  - `[SUGGESTION]`: Concrete maintainability/clarity improvement.
  - `[NIT]`: Non-blocking polish (`Nit:`). Never withhold `LGTM` for `[NIT]` items alone.

---

## 3. Dual Internal Review Rubrics (Stage 4)

### Pass 1 — Loki (SDE3 L5): LLD, Clean Code & Test Rigor
1. **LLD & Plan Fidelity**: Matches approved routes, DTOs, error codes, and slice scope; zero unused packages/dependencies.
2. **Functionality & Concurrency**: Edge cases, BVA, idempotency, stateless singletons, DB unique-index race handling (`409`).
3. **Clean Code & Complexity**: Small cohesive functions, guard clauses (`<= 2` nesting), SOLID, immutability, strict mappers, zero dead code.
4. **Performance & Security**: ESR-aligned indexes (zero N+1, clamped pagination), parameterized queries, fail-closed auth/BOLA, CRLF-sanitized logs (zero PII/secrets).
5. **Tests (`>= 95%`) & Bruno**: FIRST hermetic Unit + Integration tests (`>= 95%` coverage, BVA, BOLA); all Bruno scenarios green; tracked env files clean.
6. **Naming, Comments & Style**: Intention-revealing names, "why"-only comments, 100% formatter/linter (`spotlessCheck`) and compiler clean.

### Pass 2 — Odin (Staff L6+): HLD, ADRs & System Integrity
1. **Architectural & DDD Purity**: Preserves bounded contexts, Aggregate Root invariants, and HLD Non-Goals (YAGNI).
2. **3-Way Contract Parity**: Exact alignment across Code, API Specs (e.g., static OpenAPI JSON), and Bruno collections.
3. **Backward Compatibility & Rollback**: Expand-contract schema/wire/index safety; clean release rollback.
4. **Reliability, SLOs & Supply Chain**: Bounded latency/timeouts/memory, observability hooks, STRIDE/security boundaries, zero Critical/High CVEs, and Loki's `LGTM`.

---

## 4. Finalized Human Changelist Package (🛑 Human Gate 3)
1. If Loki or Odin raises any `[BLOCKER]`, Thor fixes every blocker, re-runs all verification gates, updates `changelist.md`, and re-submits until **both Loki and Odin grant `LGTM`**.
2. Once both Loki and Odin sign off: update `docs/design/<feature-slug>/changelist.md` with both `LGTM` verdicts, resolved review log, diff stat, `>= 95%` coverage proof, and Bruno results.
3. **STOP and present `changelist.md` to the human for explicit review and approval** before Stage 5 Git branching.
