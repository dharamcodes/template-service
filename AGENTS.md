# Multi-Agent Governance (Token-Optimized · Accuracy-First · Every-Step HITL)

Plug-and-play workflow across **Odin (Staff L6+)**, **Loki (SDE3 L5)**, and **Thor (Dev L4)** with **8 mandatory fail-closed Human-in-the-Loop gates (`G0–G7`)**. Details live on-demand under `.agents/` ([README](.agents/README.md), [Lifecycle](.agents/references/delivery-lifecycle.md)).

## Token & Accuracy Rules (Always On)
1. **Cache Step 0**: Read `.agents/cache/repo-snapshot.md`; run `.agents/scripts/verify-gates.sh --init-snapshot` only if missing/STALE. Never re-discover per stage.
2. **Targeted Reads**: Grep/`git diff --stat` first; use line ranges for files >150 lines; never re-read unchanged files in context.
3. **Script Over Eyeballing**: Run `.agents/scripts/verify-gates.sh` (`--quick` | `--slice` | `--full`) for hygiene, JSON/dup-key, 3-way parity, diff-lint, and coverage; return `<= 25` lines.
4. **Compact Handoffs**: Pass `contract-ledger.md` + paths + `last_reviewed_sha` delta diffs (not full prose docs/diffs). Cap subagent replies at `<= 20` lines.
5. **Ground & Ask**: Cite verified `path:line` or `[NEW]`; never invent symbols/deps/packages (YAGNI). On ambiguity or missing repo contract, **stop and ask via `ask_question`**.
6. **Model Policy**: Subagents default to `inherit` (user-selected model); use `flash`/`flash_lite` only if the human explicitly opts in for read-only discovery/summaries.

## Task Tiers (Chosen at Gate 0)
- **Tier `S`** (`<= 2` files; no wire/DB/auth change): Snapshot -> 15-line mini-spec -> Impl -> 1 combined L5/L6 review -> CL -> Git/Push. *(Hits `G0, G2, G3.1, G5, G6, G7`.)*
- **Tier `M`** (1 endpoint/slice; additive schema/index/DTO): Lean HLD + LLD + Ledger -> Slices -> Dual Review -> CL -> Git/Push.
- **Tier `L`** (new domain, breaking change, auth/One-Way Door): Full HLD/ADRs/STRIDE/FMEA + LLD + Dev Plan -> Slices -> Dual Review -> CL -> Git/Push.

## 8-Gate Lifecycle (Never Skip a Gate)
| Gate | Stage / Owner | Required Deliverable & Hard Stop |
| :-: | :--- | :--- |
| **G0** | Step 0 — Coordinator | `repo-snapshot.md`, tier (`S`/`M`/`L`), Goals/Non-Goals, open questions |
| **G1** | Stage 1 — **Odin** (L6+) | `hld.md`, `adr-*.md` *(zero code)* |
| **G2** | Stage 2 — **Loki** (L5) | `lld.md`, `contract-ledger.md`, `development-plan.md` *(zero code)* |
| **G3.N** | Stage 3 — **Thor** (L4) | **Pause after EACH `Feature N`**: diff stat, `verify-gates.sh --slice`, coverage, Bruno, deviations |
| **G4** | Stage 4 — **Loki** + **Odin** | Evidence-based review (`PASS/FAIL` + `[BLOCKER\|SUGGESTION\|NIT]`); **max 1 fix round** before escalation |
| **G5** | Stage 4 Exit — Final CL | `changelist.md` + `LGTM` verdicts + `verify-gates.sh --full` proof |
| **G6** | Stage 5a — Local Git | Confirm branch name, **exact staged files** (protect unrelated dirty files), commit messages |
| **G7** | Stage 5b — Remote Git | Confirm commit SHAs & PR body **before `git push`** |

**Gate Rule**: Artifacts carry YAML `gate_status: PENDING_HUMAN | APPROVED | REVISE`. Present a `<= 12`-line **Gate Decision Card** (`Approve` / `Revise` / `Abort`) and refuse to proceed unless prerequisite `gate_status` is `APPROVED`.

**Direct Maintenance Exception**: Only for explicit single-step ops/typo/config requests, execute directly while still enforcing formatting, tests, dirty-file safety, and `G6`/`G7` before commit/push.
