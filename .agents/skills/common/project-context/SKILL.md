---
name: project-context
description: >-
  Common Step 0 cached discovery (with Exemplar Anchors), symbol grounding, mandatory
  turn-budgeted batching protocol, and <=12-line Gate Decision Card template.
---

# Common: Project Context, Batching Protocol & Gate Decision Card

1. **Reuse Step 0 Snapshot & Exemplar Anchors**: Read `.agents/cache/repo-snapshot.md` (`<= 58L`, including `Exemplar Anchors` for `controller, service, dto, repo, test`). Run `.agents/scripts/verify-gates.sh --init-snapshot` **only** if missing or `Snapshot: STALE`; follow Exemplar Anchors instead of exploratory repo grep.
2. **Ground Symbols**: Cite verified `path:line` or `[NEW]` for every symbol designed, edited, or reviewed; never invent packages, error codes, or deps (YAGNI). On ambiguity, stop and call `ask_question`.
3. **Mandatory Turn-Budgeted Batching Protocol**:
   - Batch independent `read_file` calls in **Turn 1** and independent `edit_file`/`write_file` calls in **Turn 2**; line-range files `> 150L`; never re-read unchanged files in context.
   - **Loki Phase 2b LLD (`<= 3` turns)**: Turn 1 parallel read (`repo-snapshot.md`, `execution-log.md`, `hld.md`, templates/exemplars) -> Turn 2 parallel write (`lld.md`, `contract-ledger.md`, `development-plan.md`) -> Turn 3 `--quick`.
   - **Thor Phase 3a Slice (`<= 3` turns/slice)**: Turn 1 parallel read (`repo-snapshot.md + execution-log.md + contract-ledger.md + development-plan.md` + slice target files **only**; skip `hld.md`/`lld.md`) -> Turn 2 parallel write/edit slice + tick `[x]` -> Turn 3 `--slice [--test-filter <Pattern>]`.
   - **Loki / Odin Phase 3b Review (`<= 2` turns)**: Turn 1 parallel read (`.agents/cache/review-packet.md + contract-ledger.md` **only**) -> Turn 2 emit verdict (targeted file read only if a hunk requires surrounding context).
4. **Standard `<= 12`-Line Gate Decision Card**:
   - **Artifact**: clickable link(s) | **Status**: `gate_status: PENDING_BORR` | **Tier**: `S|M|L`
   - **Selected Flow** *(at `G0`)*: `[x]`/`[ ]` across the 9 steps + `aux_model_opt_in` (`false` default) + `<= 15L` mini-spec on Tier `S`
   - **Summary (`<= 3` bullets)** · **verify-gates**: 1-line status · **Risks/Deviations**: `None | item`
   - **Interactive Approval (`ask_question` mandatory)**: Invoke `ask_question` using the exact per-gate options in [norns-orchestrator/SKILL.md](../../norns-orchestrator/SKILL.md) (never ask Borr to type approvals).
