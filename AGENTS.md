# Multi-Agent Governance (Token-Optimized · Accuracy-First · Every-Step HITL)

Plug-and-play workflow orchestrated by **Norns (Orchestrator)** across **Odin (Staff L6+)**, **Loki (SDE3 L5)**, **Thor (Dev L4)**, and **Janus (Agent Improver)** with **fail-closed Borr (The Creator of All) approval gates (`G0–G8`)**. Details live on-demand under `.agents/` ([README](.agents/README.md), [Lifecycle](.agents/references/delivery-lifecycle.md)).

## Token & Accuracy Rules (Always On)
1. **Cache Step 0**: Read `.agents/cache/repo-snapshot.md`; run `.agents/scripts/verify-gates.sh --init-snapshot` only if missing/STALE. Never re-discover per stage.
2. **Targeted Reads**: Grep/`git diff --stat` first; use line ranges for files >150 lines; never re-read unchanged files in context.
3. **Script Over Eyeballing**: Run `.agents/scripts/verify-gates.sh` (`--quick` | `--slice` | `--full` | `--release`) or `.agents/scripts/run-e2e-flow.sh` (end-of-flow: tests, `>=95%` coverage, Bruno CI, full-stack deploy, Bruno deploy, teardown); returns `<= 25` lines.
4. **Compact Handoffs**: Pass `contract-ledger.md` + paths + `last_reviewed_sha` delta diffs (not full prose docs/diffs). Cap subagent replies at `<= 20` lines.
5. **Ground & Ask**: Cite verified `path:line` or `[NEW]`; never invent symbols/deps/packages (YAGNI). On ambiguity or missing repo contract, **stop and ask via `ask_question`**.
6. **Model Policy**: Subagents default to `inherit` (user-selected model); use `flash`/`flash_lite` only if **Borr** explicitly opts in for read-only discovery/summaries.

## Task Tiers (Chosen at Gate 0)
- **Tier `S`** (`<= 2` files; no wire/DB/auth change): Snapshot -> 15-line mini-spec -> Impl -> 1 combined L5/L6 review -> CL -> Git/Push -> *(optional Janus `G8`)*. *(Hits `G0, G2, G3.1, G5, G6, G7` + `G8` if errors.)*
- **Tier `M`** (1 endpoint/slice; additive schema/index/DTO): Lean HLD + LLD + Ledger -> Slices -> Dual Review -> CL -> Git/Push -> *(optional Janus `G8`)*.
- **Tier `L`** (new domain, breaking change, auth/One-Way Door): Full HLD/ADRs/STRIDE/FMEA + LLD + Dev Plan -> Slices -> Dual Review -> CL -> Git/Push -> *(optional Janus `G8`)*.

## SDLC Fail-Closed Gate Lifecycle (Orchestrated Sequentially by Norns — Never Skip a Gate)
| Gate | SDLC Phase & Owner | Required Deliverable & Hard Stop |
| :-: | :--- | :--- |
| **G0** | Phase 1: Requirements & Planning — **Norns** | `repo-snapshot.md`, `execution-log.md`, tier (`S`/`M`/`L`), Goals/Non-Goals, open questions |
| **G1** | Phase 2: System Architecture (HLD) — **Odin** (L6+) | `hld.md`, `adr-*.md` *(zero code)* |
| **G2** | Phase 3: Detailed Design (LLD) — **Loki** (L5) | `lld.md`, `contract-ledger.md`, `development-plan.md` *(zero code)* |
| **G3.N** | Phase 4: Implementation & Slice Tests — **Thor** (L4) | **Pause after EACH `Feature N`**: diff stat, `verify-gates.sh --slice`, coverage, Bruno, deviations |
| **G4** | Phase 5: Code Review & QA — **Loki** + **Odin** | Evidence-based delta review (`PASS/FAIL` + `[BLOCKER\|SUGGESTION\|NIT]`); **max 1 fix round** before escalation |
| **G5** | Phase 6: E2E Verification & Local Deploy — **Thor** (L4) | `run-e2e-flow.sh` (tests, `>=95%` cov, Bruno `ci`, local deploy, Bruno `deploy`, teardown) + `changelist.md` |
| **G6** | Phase 7a: Release Prep (Local Git) — **Thor** (L4) | Confirm branch name, **exact staged files** (protect unrelated dirty files), commit messages |
| **G7** | Phase 7b: Remote Delivery (Push/PR) — **Thor** (L4) | Confirm commit SHAs & PR body **before `git push`** |
| **G8** | Phase 8: Retrospective & Improvement — **Janus** | Triggered by **Norns** when `execution-log.md` records errors/friction: `agent-improvement-plan.md` *(zero edits until approved)* |

**Gate Rule**: Artifacts carry YAML `gate_status: PENDING_BORR | APPROVED | REVISE`. Present a `<= 12`-line **Gate Decision Card** (`Approve` / `Revise` / `Abort`) and refuse to proceed unless prerequisite `gate_status` is `APPROVED`.

**Direct Maintenance Exception**: Only for explicit single-step ops/typo/config requests, execute directly while still enforcing formatting, tests, dirty-file safety, and `G6`/`G7` before commit/push.
