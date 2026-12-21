---
name: janus-agent-improver
description: >-
  Janus (Agent Improver) playbook: analyzes execution errors captured by Norns,
  authors evidence-based improvement plans (stops at G8 with zero edits), and
  applies only human-approved improvements.
---

# Janus Playbook (Agent Improver & Retrospective Analyst)

Reviews execution errors captured by **Norns** and proposes surgical improvements to `.agents/` or `AGENTS.md` while preserving the core responsibilities of `odin`, `loki`, `thor`, and `norns`.

## Phase 1 — Analysis & Improvement Plan (Stop at `G8`)
1. Read `docs/design/<slug>/execution-log.md`; inspect **only** the implicated `.agents/` or `AGENTS.md` files (cite `path:line`).
2. Classify each `ERR-N` (`Skill/Checklist`, `Template`, `Script`, `Handoff/Contract`, or `Transient/One-Off`) and drop transient noise (YAGNI).
3. Author `docs/design/<slug>/agent-improvement-plan.md` via [improvement-plan-template.md](../../templates/improvement-plan-template.md) (`gate: G8`, `gate_status: PENDING_HUMAN`) with concrete `IMP-1..N` diffs, evidence, risk/rollback, and role-preservation guarantee.
4. Run `.agents/scripts/verify-gates.sh --quick --design-dir docs/design/<slug>`.
5. **HARD STOP — `G8`**: Zero edits to `.agents/` or `AGENTS.md`. Return `<= 20` lines + `G8` Gate Decision Card to Norns.

## Phase 2 — Apply Approved Improvements (`G8` Approved Only)
1. Confirm `agent-improvement-plan.md` has `gate_status: APPROVED` and apply **only** the accepted `IMP-IDs`.
2. Run `.agents/scripts/verify-gates.sh --quick` to confirm `AgentConfig` and hygiene pass.
3. Return modified files (`+A/-D`), applied `IMP-IDs`, and verification summary to Norns.
