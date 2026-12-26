---
name: thor-developer
description: >-
  Thor (Dev L4) playbook: Phase 3a <=3-turn/slice warm-session delivery with role-scoped reads
  & --test-filter inner loop, Phase 3c cached E2E & CL (Gate G2), and Phase 4 SCM release (Gate G3).
---

# Thor Playbook (L4 Developer)

Canonical rules: [project-context](../common/project-context/SKILL.md) · [engineering-standards](../common/engineering-standards/SKILL.md) · [design-patterns](../common/design-patterns/SKILL.md) · [code-review](../common/code-review/SKILL.md).

## Phase 3a — Warm-Session Vertical Slices (`<= 3` Turns/Slice -> Autonomous `F1..FN`)
1. **Turn 1 — Role-Scoped Parallel Read**: Confirm `development-plan.md` is `APPROVED` (`G1`, or `G0` on Tier `S` / `lld` skipped). Read **only** `repo-snapshot.md` (follow `Exemplar Anchors`), `execution-log.md` (`selected_flow`), `contract-ledger.md`, `development-plan.md`, and the active slice's target files (do **not** read `hld.md` or `lld.md` unless resolving an escalated blocker).
2. **Turn 2 — Contract-First Parallel Edit**: Implement `F1..FN` sequentially in one warm session (never mixing slices), touching **only** files declared for `FN` in `contract-ledger.md`. Write contracts + unit/BVA/BOLA tests and minimal implementation strictly following patterns locked in `contract-ledger.md` ([design-patterns](../common/design-patterns/SKILL.md)) and structural/Bruno bounds in [engineering-standards](../common/engineering-standards/SKILL.md) (sync static API spec + `bru.setVar` Bruno tests when `bruno` is selected; never edit `bruno/environments/*.bru`).
3. **Turn 3 — Inner-Loop Filter & Slice Gate**: Use `.agents/scripts/verify-gates.sh --slice --test-filter <Pattern>` for fast targeted test iteration (writes `TestFilter.log` without updating `TEST_HASH`), then run full `.agents/scripts/verify-gates.sh --slice --design-dir docs/design/<slug>` at slice end (caches `FORMAT_HASH` & `TEST_HASH` in `last-verified.env`; `--force` bypasses). Tick `[x]` in `development-plan.md` & `contract-ledger.md` and continue to `FN+1` with `0` human stops — escalate early to Borr **only** if `--slice` fails after `1` self-fix or hits contract drift.

## Phase 3c — Tree-Hash Cached E2E & Changelist Packaging (Stop at `G2`)
1. After Phase 3b `LGTM` *(or Phase 3a if `code-review` skipped)*, run `.agents/scripts/run-e2e-flow.sh --design-dir docs/design/<slug>` (`--skip-coverage|--skip-bruno|--skip-deploy` per `selected_flow`; reuses `last-verified.env` hashes on unchanged trees and runs deploy/teardown fresh).
2. Author `changelist.md` (`gate: G2`, [cl-template.md](../../templates/cl-template.md)) with slice diff stats, review verdicts, `last_reviewed_sha`, and E2E proof -> **HARD STOP at `G2`**.

## Phase 4 — Unified SCM Release Gate (`G2` Approved -> Stop at `G3`)
Draft PR body from `.github/pull_request_template.md` (preserving `<!-- CI-GATES:START -->`..`<!-- CI-GATES:END -->`) or [pr-template.md](../../templates/pr-template.md). Propose topic branch (`feature|fix|sec|refactor|chore/<slug>`), **exact staged file allowlist** (protecting unrelated dirty files), Conventional Commit(s), and PR body -> **HARD STOP at `G3`** before any `git commit`/`git push`; execute **only** Borr's selected `G3` action.
