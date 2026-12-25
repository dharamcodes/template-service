---
name: design-patterns
description: >-
  Pragmatic GoF/enterprise design pattern selection matrix, SOLID mapping, YAGNI
  anti-overengineering bounds, and minimal non-sloppy code rules for Loki, Odin, and Thor.
---

# Common: Pragmatic Design Patterns, SOLID & Minimal Clean Code

Deep Java/Spring idioms (on-demand only): [coding-standards.md](../../../references/coding-standards.md).

## 1. Default-to-Simplicity (YAGNI First)
- **Default Shape (`Direct SOLID Service`)**: Thin ingress controller/handler + stateless constructor-injected service (`private final`) + immutable `record` DTOs + compile-time mapper/repository.
- **Concrete Trigger Required**: Introduce an explicit pattern **only** when a concrete seam exists **today** (`>= 2` active variants, external SDK/wire mismatch, or composable cross-cutting concern). Speculative `"might need later"` extensibility is a **`[BLOCKER]`**.

## 2. Pragmatic Pattern Decision Matrix (`8` Canonical Patterns)
| Concrete Trigger (Today) | Pattern | SOLID | Minimal Clean Idiom | When NOT to Use (YAGNI `[BLOCKER]`) |
| :--- | :--- | :---: | :--- | :--- |
| `>= 2` interchangeable algorithms selected at runtime/config | **Strategy** | `OCP, DIP` | Narrow interface + constructor-injected `Map<Key, Strategy>` / `List<Strategy>` | `< 2` implementations or fixed 2-branch `enum switch` |
| Conditional/multi-step creation across concrete subtypes | **Factory** | `SRP, OCP, DIP` | Static factory method or stateless `*Factory` returning interface/sealed type | Trivial `new` or single concrete type construction |
| Value carrier (`1..3` fields vs `>= 4` optional fields) | **Immutable Record / Builder** | `SRP` | Java `record` + compact validation constructor (builder **only** if `>= 4` optional/nested fields) | Mutable POJO setters or builder on a `1..3`-field `record` |
| Integrating 3rd-party SDK or legacy external contract | **Adapter** | `DIP, ISP, OCP` | Thin stateless adapter translating external model to narrow domain port | Wrapping internal classes already owned by the module |
| Adding optional cross-cutting behavior (cache, metric, retry) | **Decorator** | `OCP, SRP` | Implements same narrow interface and delegates core work cleanly | Single fixed path or framework annotation/aspect already covers it |
| Fixed invariant algorithm steps with `1..2` customizable hooks | **Template Method** | `OCP, LSP` | `final` orchestration method + `protected abstract` hooks (`<= 1` inheritance level; prefer Strategy first) | Deep hierarchies (`> 1` level) or shared mutable base state |
| Persistence access or composable dynamic filter predicates | **Repository / Specification** | `DIP, ISP, SRP` | Declarative repository interface + ESR-indexed query / typed predicate builder | Pass-through wrapper class around an existing Spring repository |
| Decoupling secondary side effects from core state mutation | **Observer / Domain Event** | `OCP, SRP, DIP` | Immutable event `record` + explicit listener boundary | Mandatory sequential step needing immediate inline return/rollback clarity |

## 3. Anti-Sloppiness & Minimal Clean Code Checklist
- **Locked Pattern Fidelity**: Implement **only** patterns justified in `lld.md` and locked in `contract-ledger.md` (or `Direct SOLID Service`); zero unapproved pattern invention during coding.
- **Zero Speculative Ceremony**: Ban single-impl `IFoo`/`FooImpl` interfaces when only `1` implementation exists and no external/architectural port requires inversion.
- **Zero Boilerplate & Dead Weight**: Ban pass-through delegate methods/wrappers, unused helpers/params/imports, commented-out code, boolean flag params, and mutable request state.
- **Tight Structural Bounds**: Functions `<= 30` lines (single level of abstraction), nesting `<= 2` via guard clauses, `private final` constructor DI, immutable `record`s, exhaustive `enum switch` (no catch-all `default`), and `List.copyOf`/`Map.copyOf` returns (never `null` collections).
