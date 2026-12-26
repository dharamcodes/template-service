# SDLC 4-Gate Balanced HITL Delivery Lifecycle (`G0–G3` + Conditional `G4`)

Deterministic 5-phase **SDLC** workflow orchestrated by **Norns (Orchestrator)** across **Odin (Staff L6+)**, **Loki (SDE3 L5)**, **Thor (Dev L4)**, **Janus (Agent Improver)**, and **Borr (The Creator of All)** with **4 fail-closed Borr approval gates (`G0–G3`) + conditional `G4` (`ERR > 0` only)**. *(Borr-facing reference — not auto-loaded into every turn.)*

```mermaid
flowchart TD
    Req["User Requirement"] --> P1["Phase 1: Scope, Tier & Flow Selection\nNorns: Snapshot + Tier + 9-Step Flow Form\n(Tier S embeds <=15-line mini-spec)"]
    P1 --> G0{"G0 (Borr)\nApprove Scope & Flow"}
    G0 -- "Tier M/L (hld/lld selected)" --> P2a["Phase 2a: Architecture (HLD)\nOdin: Separate hld.md (+ ADRs on L)"]
    P2a -- "0-stop handoff" --> P2b["Phase 2b: Detailed Design (LLD)\nLoki: lld.md (Pattern Table) + Ledger + Dev Plan"]
    P2b --> P2c["Phase 2c: Odin G1 Pattern & YAGNI Audit\nPASS or REVISE (<=1 Loki loop) + --quick"]
    P2c --> G1{"G1 (Borr)\nApprove HLD + LLD + Plan"}
    G0 -- "Tier S (or design skipped)" --> P3a
    G1 -- "Approve" --> P3a["Phase 3a: Warm-Session Slices\nThor: Feature 1..N + verify-gates --slice each\n(Fail-fast to Borr ONLY on >1 fail or drift)"]
    P3a --> P3b["Phase 3b: Parallel Delta Code Review\nLoki (Pass 1) || Odin (Pass 2) in same turn\n(<=1 Thor auto-fix + --slice; escalates blockers)"]
    P3b -- "Both LGTM" --> P3c["Phase 3c: Tree-Hash Cached E2E & CL\nThor: run-e2e-flow.sh + changelist.md"]
    P3c --> G2{"G2 (Borr)\nApprove Code, Reviews & E2E CL"}
    G2 -- "Approve" --> P4["Phase 4: Release Prep & Delivery\nThor: Branch + Exact Staged Files + Commit + PR"]
    P4 --> G3{"G3 (Borr)\nCommit+Push+PR | Local | Skip"}
    G3 -- "ERR == 0 (or retro skipped)" --> Done["Done (0 extra stops)"]
    G3 -- "ERR > 0 & retro selected" --> P5["Phase 5: Conditional Retrospective\nJanus: agent-improvement-plan.md (0 edits)"]
    Err["Abort / Escalation\nwith ERR > 0"] -. "Norns triggers" .-> P5
    P5 --> G4{"G4 (Borr)\nAccept IMP-1..N?"}
    G4 -- "Accept" --> P5b["Janus Applies Accepted IMPs\n+ verify-gates --quick"] --> Done
    G4 -- "Decline" --> Done
```

> **Norns Cross-Cutting Spine**: At **`G0`**, Norns lists all 9 default flow steps (`hld`, `lld`, `coding`, `code-review`, `coverage`, `bruno`, `local-deploy`, `git-commit-pr`, `retrospective`) and opens an interactive `ask_question` multi-select form for **Borr (The Creator of All)** to pick which steps to incorporate. Deselected steps are recorded in `execution-log.md` (`skipped_flow`) and bypassed cleanly; every active gate (`G0–G3`, plus `G4` when `ERR > 0`) remains fail-closed (`gate_status: APPROVED`) via an interactive `ask_question` form (never asking Borr to type approvals in chat). Norns logs all tool/test failures, `[BLOCKER]`s, and gate revisions (`ERR-N`) into `execution-log.md` and auto-skips **Janus** (`G4`) with `0` stops whenever `ERR == 0`.

## Role & Responsibility Matrix
| Agent / Role | Owned SDLC Phases | Write Scope | Hard Boundary |
| :--- | :--- | :--- | :--- |
| **Norns** (Orchestrator) | Phase 1 (`G0`), all gate handoffs (`G0–G4`), parallel review dispatch, error capture | `execution-log.md`, `gate_status` updates | Never writes HLD, LLD, code, or reviews; strictly fail-closed |
| **Odin** (Staff L6+) | Phase 2a separate `hld.md`, Phase 2c `G1` Pattern Audit (Tier `M`/`L`), Phase 3b Pass 2 Review (`G2`) | `docs/design/<slug>/` only | Zero production/test code; refuses Phase 2a without `G0` |
| **Loki** (SDE3 L5) | Phase 2b `lld.md` (Pattern Table), Ledger & Dev Plan (`G1`), Phase 3b Pass 1 Review (`G2`) | `docs/design/<slug>/` only | Zero production/test code; no speculative patterns (`Direct SOLID Service` default) |
| **Thor** (Dev L4) | Phase 3a Warm `F1..FN` (`--slice` each), Phase 3c E2E/CL (`G2`), Phase 4 SCM (`G3`) | Active `Feature N` files + `changelist.md` | Locked patterns + minimal Clean Code; fail-fast on `>1` slice fail/drift; zero commit/push `<G3` |
| **Janus** (Improver) | Phase 5 Conditional Retrospective (`G4`, only if `ERR > 0`) | `agent-improvement-plan.md` *(Phase 1)*; accepted `.agents/` files *(Phase 2)* | Auto-skipped when `ERR == 0`; zero unapproved edits; preserves Odin/Loki/Thor/Norns roles |
| **Borr** (The Creator of All) | Final authority on every active gate (`G0–G3` + conditional `G4`) | Approvals (`APPROVED` / `REVISE` / `DECLINED`) | Fail-closed: workflow halts at `G0–G4` until explicit Borr sign-off |

## Tier Fast-Track Matrix
| Tier | Scope | SDLC Phases Executed | Human Gates Hit |
| :-: | :--- | :--- | :--- |
| **S** | `<= 2` files; no wire/DB/auth change | Phase 1 *(embeds `<=15`-line mini-spec)*, Phase 3 *(warm slice + combined L5/L6 review + E2E/CL)*, Phase 4 *(+ Phase 5 only if `ERR > 0`)* | `G0, G2, G3` *(+ `G4` if `ERR > 0`)* |
| **M** | 1 endpoint/slice; additive schema/index/DTO | Phase 1, Phase 2 *(lean `hld.md` -> 0-stop -> `lld.md`/Ledger/Plan + Odin `G1` audit)*, Phase 3 *(warm `F1..FN` + parallel `Loki \|\| Odin` + E2E/CL)*, Phase 4 *(+ Phase 5 if `ERR > 0`)* | `G0, G1, G2, G3` *(+ `G4` if `ERR > 0`)* |
| **L** | New domain, breaking change, auth/One-Way Door | Phase 1, Phase 2 *(full `hld.md`/ADRs/STRIDE/FMEA/PRR -> 0-stop -> `lld.md`/Ledger/Plan + Odin `G1` audit)*, Phase 3, Phase 4 *(+ Phase 5 if `ERR > 0`)* | `G0, G1, G2, G3` *(+ `G4` if `ERR > 0`)* |

## Standard 12-Line Gate Decision Card + Interactive Form (`ask_question`)
Every active gate (`G0–G3`, plus `G4` when `ERR > 0`) displays this card AND immediately invokes **`ask_question`** with selectable options (never asking Borr to type approvals in chat):
```markdown
### 🛑 GATE [G0|G1|G2|G3|G4] — [SDLC Phase]
- **Artifact**: `[clickable link(s)]`
- **Status**: `gate_status: PENDING_BORR` | **Tier**: `[S|M|L]`
- **Summary (<= 3 bullets)**: `[delta / decisions]`
- **Verification**: `verify-gates / run-e2e-flow compact 1-line summary`
- **Risks / Deviations / Open Items**: `[None | item]`
- **Form (`ask_question`)**: `(Recommended) Approve & continue` | `Revise (specify changes)` | `Pause / Abort`
```
*(At `G0`, include the 9-step multi-select flow checklist; at `G3`, options are `(Recommended) Commit, push & create PR` | `Commit locally only (no push)` | `Revise branch / files / message` | `Skip Git actions`; at `G4`, options are `(Recommended) Accept all IMPs` | `Accept selected IMP-IDs` | `Revise plan` | `Decline & close`.)*

## SDLC Gate Contracts
| Gate | SDLC Phase | Entry Precondition | Outputs & Verification | Speed & Token Optimization |
| :-: | :--- | :--- | :--- | :--- |
| **G0** | 1. Scope, Tier & Flow Selection | User request | `repo-snapshot.md`, `execution-log.md`, tier, **9-step `selected_flow`**, Goals/Non-Goals *(+ `<=15`-line mini-spec on Tier `S`)* | Cached Step 0 via `manifest_hash`; Tier `S` skips `G1` completely |
| **G1** | 2. Unified Architecture & Detailed Design | `G0` approved *(Tier `M`/`L`)* | Separate `hld.md` (+ `adr-*.md` on `L`) -> `lld.md` (Pattern Table + Odin `G1` `PASS`), `contract-ledger.md`, `development-plan.md` + `--quick` | **0 human pause** between Odin HLD and Loki LLD; `<= 120`-line Ledger; max `1` audit loop |
| **G2** | 3. Autonomous Build, Parallel Review & E2E | `G1` approved *(or `G0` on Tier `S`)* | Warm `Feature 1..N` (`--slice` each) + parallel `Loki \|\| Odin` `LGTM` + `run-e2e-flow.sh` + `changelist.md` | Warm Thor context across slices; parallel review turn; `last-verified.env` skips redundant test re-runs |
| **G3** | 4. Release — Commit, Push & PR | `G2` approved | Topic branch, **exact staged file allowlist** (protects dirty files), Conventional Commit(s), PR body | Single SCM gate covers local-only or commit+push+PR safely |
| **G4** | 5. Conditional Retrospective | `ERR > 0` in `execution-log.md` & `retrospective` selected | `agent-improvement-plan.md` (`IMP-1..N`, zero unapproved edits) -> apply accepted + `--quick` | **0 stops on clean runs (`ERR == 0`)**; reads only implicated files |
