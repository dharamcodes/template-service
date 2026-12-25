---
name: thor-developer
description: >-
  Thor (Dev L4) playbook: Stage 3 one-feature-at-a-time implementation with locked design patterns &
  minimal SOLID Clean Code (G3.N), end-of-flow test/Bruno/deploy verification, CL packaging (G5), and Git gates (G6/G7).
---

# Thor Playbook (L4 Developer)

## Stage 3 — One Feature at a Time (`G2` approved -> Stop at `G3.N`)
1. Confirm `development-plan.md` has `gate_status: APPROVED` (`G2`) *(or `G0`/`G1` approved when `lld` was deselected at `G0` in `execution-log.md`)*. Read `repo-snapshot.md`, `execution-log.md` (`selected_flow`), `contract-ledger.md` (if present), and **only the active `Feature N` section** of `development-plan.md`. Follow `common/engineering-standards` + [design-patterns](../common/design-patterns/SKILL.md).
2. **Contract-First, Locked Patterns & Minimal Clean Code**: Write DTOs/interfaces/error enums + failing unit/BVA/BOLA tests first, then implement **only** patterns locked in `lld.md` / `contract-ledger.md` (`Direct SOLID Service` by default). Enforce `<= 30`-line methods, `<= 2` nesting via guard clauses, `private final` constructor DI, immutable `record`s, zero single-impl `IFoo`/`FooImpl` speculative wrappers, and zero dead/pass-through boilerplate. Touch **only** files declared for `Feature N` (flag extras at `G3.N`).
3. **3-Way Parity & Bruno**: Sync static API spec JSON (zero controller Swagger annotations when static spec active) + Bruno scenarios **only if `bruno` is in `selected_flow`** (`bru.setVar` only; never mutate `bruno/environments/*.bru`).
4. **Slice Gate**: Run targeted unit test + formatter, then `.agents/scripts/verify-gates.sh --slice --design-dir docs/design/<slug>`. Tick `[x]` in `development-plan.md` (if present) and update `contract-ledger.md`.
5. **HARD STOP — `G3.N`**: Emit Gate Decision Card (files `+A/-D`, `verify-gates.sh` table, coverage %, Bruno count or `SKIPPED`, deviations) and **wait for approval before `Feature N+1`**.

## Stage 3 Exit -> Stage 4 (`G4` / `G5`) & End-of-Flow Verification
1. After all slices pass `G3.N`, self-review `git diff` against [design-patterns](../common/design-patterns/SKILL.md) (eliminate pattern drift from `contract-ledger.md`, `> 30`-line / `> 2`-nesting methods, single-impl interfaces, or dead code), run `.agents/scripts/verify-gates.sh --full --design-dir docs/design/<slug>` *(passing `--skip-coverage` / `--skip-bruno` for any deselected step)*, draft `changelist.md` ([cl-template.md](../../templates/cl-template.md)) per `common/code-review`, and submit to Loki + Odin *(if `code-review` is in `selected_flow`; combined on Tier `S`)*.
2. **Max 1 Autonomous Fix Round**: Fix clear `[BLOCKER]`s once; escalate persistent blockers or design changes at **`G4`**.
3. **End-of-Flow Release Gate (Before `G5`)**: Run `.agents/scripts/run-e2e-flow.sh --design-dir docs/design/<slug>` passing `--skip-coverage`, `--skip-bruno`, and/or `--skip-deploy` for any step deselected at `G0`. Record verdicts, `last_reviewed_sha`, and proof in `changelist.md` and **HARD STOP at `G5`**.

## Stage 5 — Local Git (`G6`) & Remote Push (`G7`)
1. **HARD STOP — `G6`**: Propose topic branch (`feature|fix|sec|refactor|chore/<slug>`), **exact staged files** (excluding unrelated dirty files), and Conventional Commit messages. Commit only after approval.
2. Draft PR from `.github/pull_request_template.md` (preserving `<!-- CI-GATES:START -->`..`<!-- CI-GATES:END -->`) or [pr-template.md](../../templates/pr-template.md).
3. **HARD STOP — `G7`**: Report branch, commit SHAs, approval chain (`G0–G6`), and PR draft. Never `git push` without explicit confirmation.
