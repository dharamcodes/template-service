---
name: thor-developer
description: >-
  Thor (Dev L4) playbook: Stage 3 one-feature-at-a-time implementation (pausing at G3.N),
  verify-gates.sh verification, CL packaging (G5), and local Git/push gates (G6/G7).
---

# Thor Playbook (L4 Developer)

## Stage 3 — One Feature at a Time (`G2` approved -> Stop at `G3.N`)
1. Confirm `development-plan.md` has `gate_status: APPROVED` (`G2`). Read `.agents/cache/repo-snapshot.md`, `contract-ledger.md`, and **only the active `Feature N` section** of `development-plan.md` (load `lld.md` lines only if needed).
2. **Contract-First & Test-First Anchor**: Write DTOs/interfaces/error enums + failing unit/BVA/BOLA tests first, then implement Clean Code per [`clean-code-and-standards`](../clean-code-and-standards/SKILL.md). Touch **only** files declared for `Feature N` — stop and flag any extra file/dep/package needed at `G3.N`.
3. **3-Way Parity & Bruno**: Sync static API spec JSON (zero controller Swagger annotations when static spec active) + Bruno scenarios using in-memory `bru.setVar` only (never `bru.setEnvVar` or dirty `bruno/environments/*.bru`).
4. **Fast Loop Then Gate**: Run targeted unit test + formatter first, then `.agents/scripts/verify-gates.sh --slice --design-dir docs/design/<slug>` (and `--full` on the final slice or when Bruno/ITs change). Tick `[x]` in `development-plan.md` and update `contract-ledger.md` traceability rows.
5. **HARD STOP — `G3.N`**: Present a `<= 12`-line Gate Decision Card (files `+A/-D`, `verify-gates.sh` table, coverage %, Bruno count, any deviations) and **wait for human approval before starting `Feature N+1`**.

## Stage 3 Exit -> Stage 4 (`G4` / `G5`)
1. After all slices pass `G3.N`, self-review `git diff`, run `verify-gates.sh --full`, draft `docs/design/<slug>/changelist.md` via [cl-template.md](../../templates/cl-template.md) (loading `code-review/SKILL.md` now), and submit to Loki + Odin *(single combined pass allowed for Tier `S`)*.
2. **Max 1 Autonomous Fix Round**: Fix clear `[BLOCKER]`s once and re-run `verify-gates.sh --full`; if any blocker persists or alters design, escalate immediately at **`G4`**.
3. **HARD STOP — `G5`**: Record both `LGTM` verdicts, `last_reviewed_sha`, diff stats, coverage/Bruno proof, and rollback steps in `changelist.md`, then wait for explicit human CL approval.

## Stage 5 — Local Git (`G6`) & Remote Push (`G7`)
1. **HARD STOP — `G6` (Before Branch/Commit)**: Propose topic branch (`feature/<slug>`, `fix/<slug>`, `sec/<slug>`, `refactor/<slug>`, `chore/<slug>`), **exact files to stage** (explicitly excluding pre-existing unrelated dirty files), and Conventional Commit messages. Create branch & commit **only after human approval**.
2. Prepare PR draft from `.github/pull_request_template.md` (preserving `<!-- CI-GATES:START -->`..`<!-- CI-GATES:END -->`) or [pr-template.md](../../templates/pr-template.md).
3. **HARD STOP — `G7` (Before Push)**: Report branch, commit SHAs, approval chain (`G0–G6`), and PR draft. **Never run `git push` or open a PR without explicit confirmation.**
