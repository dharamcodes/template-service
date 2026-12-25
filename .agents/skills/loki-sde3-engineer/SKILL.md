---
name: loki-sde3-engineer
description: >-
  Loki (SDE3 L5) playbook: Stage 2 LLD (with pragmatic design pattern & SOLID decisions),
  contract ledger & vertical Feature Plan (stops at G2) and Stage 4 SDE3 delta code review (stops at G4/G5).
---

# Loki Playbook (L5 SDE3)

## Stage 2 — LLD, Pattern Decisions, Contract Ledger & Slice Plan (`G1` approved -> Stop at `G2`)
1. Confirm `hld.md` has `gate_status: APPROVED` (`G1`) *(or `G0` approved when `hld` was deselected at `G0` / Tier `S` 15-line mini-spec)*. Follow `common/project-context`, `common/engineering-standards`, and [design-patterns](../common/design-patterns/SKILL.md); honor `selected_flow` from `execution-log.md` (omit Bruno scenarios if `bruno` is deselected).
2. Author under `docs/design/<slug>/` (`gate_status: PENDING_BORR`):
   - `lld.md` ([lld-template.md](../../templates/lld-template.md)): SOLID modules, **Design Pattern & SOLID Decisions** table (`Direct SOLID Service` by default unless a concrete trigger exists today + `Why Not Simpler` YAGNI proof), immutable `record` DTOs, versioned `/api/v1/...` (`<= 2` nesting, paging `1..100`), verbatim error mapping, ESR indexes, idempotency (`409`), bounded caches, observability, Mermaid flows (no raw HTML).
   - `contract-ledger.md` ([contract-ledger-template.md](../../templates/contract-ledger-template.md)): `<= 120`-line handoff ledger locking `Approved Patterns & Bounds` + `REQ-ID -> Slice -> Test -> Bruno -> File` matrix.
   - `development-plan.md` ([dev-plan-template.md](../../templates/dev-plan-template.md)): ordered vertical slices `Feature 1..N` with exact file allowlists, `>= 95%` JUnit/BVA/BOLA/concurrency tests, Bruno scenarios, and verify commands.
3. Run `.agents/scripts/verify-gates.sh --quick --design-dir docs/design/<slug>`.
4. **Odin `G2` Pattern Handoff & HARD STOP — `G2`**: Zero production/test code. On Tier `M`/`L`, hand off `lld.md` + `contract-ledger.md` via Norns for Odin's `G2` Pattern & YAGNI Audit (revise at most **once** if Odin returns `REVISE`); emit Gate Decision Card and wait for Borr `gate_status: APPROVED`.

## Stage 4 — SDE3 Delta Review (`G4` / `G5`)
Execute `common/code-review` **Pass 1** + [design-patterns](../common/design-patterns/SKILL.md) in fresh context: mark unapproved patterns, SOLID violations, single-impl `IFoo`/`FooImpl` ceremony, `> 30`-line / `> 2`-nesting methods, or dead/pass-through boilerplate as `[BLOCKER]`. Grant `LGTM (SDE3)` only with zero `[BLOCKER]`s and hand off to Odin *(or combine on Tier `S`)*.
