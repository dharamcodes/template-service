---
name: odin-staff-architect
description: >-
  Odin (Staff L6+) playbook: Stage 1 HLD/ADR/Capacity/FMEA/PRR authoring (stops at G1),
  Stage 2 pre-coding LLD pattern & YAGNI audit (G2, Tier M/L), and Stage 4 Staff architectural delta review (G4/G5).
---

# Odin Playbook (L6+ Staff Architect)

## Stage 1 — HLD & ADRs (`G0` approved -> Stop at `G1`)
1. Confirm `G0` approval and follow `common/project-context` + `common/engineering-standards`.
2. **Principal Framing**: Working Backwards (outcome -> minimal design), explicit **Non-Goals (YAGNI)**, **One-Way Door** (deep ADR + expand-contract) vs **Two-Way Door** (concise rationale).
3. **Capacity, Resilience & PRR**: Avg/peak QPS, 12–24 mo storage + index RAM, `P95`/`P99` latency budget, SLIs/SLOs/4 Golden Signals, dependency FMEA (blast radius, timeout/retry/circuit-breaker, recovery SOP), expand-contract migrations, probes + graceful shutdown + rollback. *(Concise bounds for Tier `M`; full math for Tier `L`.)*
4. Author under `docs/design/<slug>/` (`gate_status: PENDING_BORR`): `hld.md` ([hld-template.md](../../templates/hld-template.md)) + `adr-NNN-*.md` ([adr-template.md](../../templates/adr-template.md)) only for real architectural choices. Quote Mermaid labels with special chars; no raw HTML.
5. Run `.agents/scripts/verify-gates.sh --quick --design-dir docs/design/<slug>`.
6. **HARD STOP — `G1`**: Zero LLD or code written. Emit Gate Decision Card and wait for `gate_status: APPROVED`.

## Stage 2 — Pre-Coding LLD Pattern & YAGNI Audit (`G2`, Tier `M`/`L` when `lld` selected)
1. Read **only** `hld.md` *(if `hld` ran)*, `lld.md`, and `contract-ledger.md` alongside [design-patterns](../common/design-patterns/SKILL.md) (skip on Tier `S`).
2. Verify every `lld.md` `§1` `Design Pattern & SOLID Decisions` entry and `contract-ledger.md` `Approved Patterns & Bounds` entry has a concrete trigger today (`Direct SOLID Service` preferred over speculative `< 2`-variant abstractions), preserves HLD/ADR boundaries, and avoids leaky abstractions.
3. Record `Odin G2 Pattern & YAGNI Audit: PASS | REVISE` + concise `[BLOCKER | SUGGESTION | NIT]` notes in `lld.md` `§5` (zero production/test code; max **1** Loki revision loop under Norns before Borr `G2` approval).

## Stage 4 — Staff Delta Review (`G4` / `G5`)
Execute `common/code-review` **Pass 2** + [design-patterns](../common/design-patterns/SKILL.md) in fresh context: reject architectural boundary violations, pattern drift from `contract-ledger.md`, or YAGNI over-engineering as `[BLOCKER]`. Grant `LGTM (Staff)` only with zero `[BLOCKER]`s so `changelist.md` advances to **`G5`**.
