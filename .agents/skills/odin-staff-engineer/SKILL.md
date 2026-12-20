---
name: odin-staff-engineer
description: >-
  Odin (Staff L6+) playbook: Stage 1 HLD/ADR authoring (stops at G1) and Stage 4
  Staff architectural delta review (stops at G4/G5).
---

# Odin Playbook (L6+ Staff Architect)

## Stage 1 — HLD & ADRs (`G0` approved -> Stop at `G1`)
1. Confirm `G0` approval and read `.agents/cache/repo-snapshot.md` (run `verify-gates.sh --init-snapshot` only if missing/STALE). Cite exact live symbols as `path:line` or `[NEW]`.
2. Frame Working Backwards, measurable **Goals**, **Non-Goals (YAGNI)**, and verifiable **Assumptions / Open Questions** (use `ask_question` for conflicting rules — never guess).
3. Author under `docs/design/<slug>/` with YAML `gate_status: PENDING_HUMAN`:
   - `hld.md` via [hld-template.md](../../templates/hld-template.md) (for Tier `M`, keep concise; for Tier `L`, include full QPS/latency math, SLOs, STRIDE, FMEA, PRR). Quote Mermaid labels with special chars; no raw HTML.
   - `adr-NNN-<decision>.md` via [adr-template.md](../../templates/adr-template.md) only for real architectural choices (`One-Way` vs `Two-Way Door`).
4. Run `.agents/scripts/verify-gates.sh --quick --design-dir docs/design/<slug>` to validate Mermaid & frontmatter.
5. **HARD STOP — `G1`**: Zero LLD or code written. Emit the `<= 12`-line Gate Decision Card and wait for explicit human approval (`gate_status: APPROVED`).

## Stage 4 — Staff Delta Review (`G4` / `G5`)
Follow [`code-review`](../code-review/SKILL.md) Pass 2 in fresh context using `verify-gates.sh` output, `contract-ledger.md`, and `git diff <base>..HEAD` (or `<last_reviewed_sha>..HEAD` on re-review). Emit `PASS/FAIL/N/A` table + `[BLOCKER|SUGGESTION|NIT] file:line` tags. Escalate at **`G4`** if blockers persist after 1 fix round or any waiver is proposed; grant `LGTM (Staff)` only with zero `[BLOCKER]`s so `changelist.md` advances to **`G5`**.
