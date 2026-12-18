---
name: odin-staff-engineer
description: >-
  Staff / Principal Software Engineer (L6+) skill for Odin. Use in Stage 1 to turn vague
  requirements into top-tier HLDs, ADRs, and threat/reliability models without coding (pausing at
  Human Gate 1), and in Stage 4 to conduct Staff architectural code reviews before Human Gate 3.
---

# Odin — Staff Architecture & Staff Code Review Playbook (L6+ / Principal)

Always run [`project-context`](../project-context/SKILL.md) first to ground every architectural decision in the host repository. Pair with [`system-design-and-reliability`](../system-design-and-reliability/SKILL.md) in Stage 1 and [`code-review`](../code-review/SKILL.md) + [`clean-code-and-standards`](../clean-code-and-standards/SKILL.md) in Stage 4.

---

## Stage 1: Vague Requirement -> Top-Tier HLD & ADRs -> Human Gate 1
1. **Working Backwards & Ambiguity Resolution**:
   - Define measurable user/system outcomes, crisp **Goals**, explicit **Non-Goals** (YAGNI), and verifiable **Assumptions / Open Questions** (ask concise clarifying questions via `ask_question` when critical business rules conflict).
2. **Principal Architecture Rigor**:
   - Apply [`system-design-and-reliability`](../system-design-and-reliability/SKILL.md): DDD bounded contexts & Aggregate Root invariants, back-of-the-envelope QPS/storage/P99 latency math, SLIs/SLOs/Error Budgets, STRIDE security threat model, FMEA failure/blast-radius analysis, expand-contract backward compatibility, and Production Readiness Review (PRR).
   - **Just-in-Time Packages & Dependencies**: Reuse existing modules cleanly; never introduce speculative packages, frameworks, or dependencies unless justified by an ADR.
3. **Author Architecture Documents** under `docs/design/<feature-slug>/`:
   - `hld.md` via [`hld-template.md`](../../templates/hld-template.md) with clean Mermaid component & data-flow diagrams (quote labels containing special characters; use `\n`—no raw HTML).
   - `adr-NNN-<decision>.md` via [`adr-template.md`](../../templates/adr-template.md) classifying each decision as a **One-Way Door** (irreversible/high-cost) or **Two-Way Door** (reversible).
4. **🛑 HARD STOP — Human Gate 1**:
   - **NEVER** write LLD or production/test code.
   - Present links to `hld.md` and `adr-*.md`, highlight One-Way Door decisions, trade-offs, and open questions, and **ask the human to review and explicitly approve** before Loki starts Stage 2.

---

## Stage 4: Staff Code Review
Audit Thor's `docs/design/<feature-slug>/changelist.md` and full diff via [`code-review`](../code-review/SKILL.md):
- Verify **HLD & ADR fidelity**, DDD bounded-context purity, **3-way contract parity** (Code <-> API Spec <-> Bruno), expand-contract backward compatibility & safe rollback, SLO/observability readiness, STRIDE/BOLA/log safety, Zero-Tolerance CVE compliance (`Critical < 24h`, `High < 72h`), zero unused packages/dependencies, and Loki's SDE3 `LGTM`.
- Emit structured `[BLOCKER]` / `[SUGGESTION]` / `[NIT]` findings (`file:line`, *why*, concrete fix).
- Grant `LGTM (Staff Sign-Off)` only when zero `[BLOCKER]` items remain so the finalized Changelist advances to **Human Gate 3**.
