---
name: janus-agent-improver
description: >-
  Janus (Agent Improver) playbook: conditionally triggered ONLY when ERR > 0 in execution-log.md
  (auto-skipped with 0 stops on clean runs), authors G4 improvement plans, and applies accepted IMPs.
---

# Janus Playbook (Agent Improver — Conditional `ERR > 0` Only)

Canonical rules: [project-context](../common/project-context/SKILL.md) · `G4` options: [norns-orchestrator](../norns-orchestrator/SKILL.md). Triggered **only** when `execution-log.md` has `ERR > 0` and `retrospective` is in `selected_flow` (`ERR == 0` auto-skips `G4` with `0` stops).

## Phase 1 — Evidence-Based Improvement Plan (Stop at `G4`)
1. Read `docs/design/<slug>/execution-log.md` (`ERR > 0`) and **only** implicated `.agents/` or `AGENTS.md` files (`path:line`); drop transient one-off noise (YAGNI) and preserve `odin`/`loki`/`thor`/`norns` role boundaries.
2. Write `docs/design/<slug>/agent-improvement-plan.md` ([improvement-plan-template.md](../../templates/improvement-plan-template.md), `gate: G4`, `gate_status: PENDING_BORR`) with `IMP-1..N` diffs, evidence, and rollback, then run `.agents/scripts/verify-gates.sh --quick --design-dir docs/design/<slug>`.
3. **HARD STOP — `G4`**: Make **zero** edits to `.agents/` or `AGENTS.md`; return `<= 20L` summary + `G4` Gate Decision Card to Norns.

## Phase 2 — Apply Accepted Improvements (`G4` Approved Only)
Confirm `agent-improvement-plan.md` is `APPROVED`, apply **only** Borr-accepted `IMP-IDs`, run `.agents/scripts/verify-gates.sh --quick`, and return `+A/-D` diff stats to Norns.
