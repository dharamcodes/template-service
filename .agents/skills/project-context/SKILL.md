---
name: project-context
description: >-
  Cached Step 0 repository discovery. Run verify-gates.sh --init-snapshot once
  and reuse .agents/cache/repo-snapshot.md across all agents until manifests change.
---

# Step 0 — Cached Project Context (Run Once)

Never re-scan manifests, packages, error catalogs, or test tooling in every stage.

1. **Reuse First**: Read `.agents/cache/repo-snapshot.md` (<= 60 lines). If missing or `verify-gates.sh --quick` reports `Snapshot: STALE`, run `.agents/scripts/verify-gates.sh --init-snapshot` once and re-read it.
2. **Verify Symbols Before Citing**: Grep/read exact `path:line` only for symbols you design, modify, or review. Never invent packages, error codes, or deps (YAGNI — add only when a feature requires them).
3. **Gate 0 Confirmation**: Present the snapshot summary, task tier (`S`/`M`/`L`), Goals/Non-Goals, and open questions to the human and **stop until Gate 0 is approved**.
