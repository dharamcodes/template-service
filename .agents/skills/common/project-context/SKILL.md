---
name: project-context
description: >-
  Common Step 0 cached discovery, symbol grounding, and standard Gate Decision Card
  format shared across all agents.
---

# Common: Project Context & Gate Contract

1. **Reuse Snapshot**: Read `.agents/cache/repo-snapshot.md` (`<= 60` lines). Run `.agents/scripts/verify-gates.sh --init-snapshot` only if missing or `Snapshot: STALE`.
2. **Ground Symbols**: Cite verified `path:line` or `[NEW]` for every symbol you design, edit, or review; never invent packages, error codes, or deps (YAGNI). On ambiguity, stop and call `ask_question`.
3. **Standard `<= 12`-Line Gate Decision Card + Interactive Approval Form** (used at every selected `G0–G8` stop):
   - **Artifact**: clickable link(s) | **Status**: `gate_status: PENDING_BORR` | **Tier**: `S|M|L`
   - **Selected Flow** *(required at `G0`)*: list all default steps with `[x]` / `[ ]` so Borr approves what runs and what is skipped
   - **Summary (`<= 3` bullets)** · **verify-gates**: compact 1-line summary · **Risks/Deviations**: `None | item`
   - **Interactive Form (`ask_question` — Mandatory)**: Norns (or the active main agent) MUST invoke `ask_question` with selectable options instead of asking Borr to type in chat:
     - **`G0`**: multi-select flow steps (`is_multi_select: true`) + open questions (if any) + approval (`(Recommended) Approve & continue` | `Revise (specify changes)` | `Pause / Abort`)
     - **`G1–G7`**: `(Recommended) Approve & continue` | `Revise (specify changes)` | `Pause / Abort`
     - **`G8`**: `(Recommended) Accept all IMPs` | `Accept selected IMP-IDs` | `Revise plan` | `Decline & close`
