# SDLC Every-Step HITL Delivery Lifecycle (`G0–G8`)

Deterministic 8-phase **SDLC** workflow orchestrated sequentially by **Norns (Orchestrator)** across **Odin (Staff L6+)**, **Loki (SDE3 L5)**, **Thor (Dev L4)**, **Janus (Agent Improver)**, and **Borr (The Creator of All)** with **fail-closed Borr approval gates on every phase (`G0–G8`)**. *(Borr-facing reference — not auto-loaded into every turn.)*

```mermaid
flowchart TD
    Req["User Requirement"] --> P1["Phase 1: Requirements, Planning & Flow Selection\nNorns: Snapshot + Tier + Default Flow Checklist"]
    P1 --> G0{"G0 (Borr)\nApprove Scope & Selected Flow"}
    G0 -- "hld selected" --> P2["Phase 2: System Architecture (HLD)\nOdin: hld.md + ADRs (0 code)"]
    G0 -- "hld skipped" --> P3
    P2 --> G1{"G1 (Borr)\nHLD / ADRs"}
    G1 -- "Approve" --> P3["Phase 3: Detailed Design (LLD)\nLoki: lld.md (Pattern Table) + Ledger + Dev Plan (0 code)"]
    P3 -- "Tier M / L" --> P3O["Odin G2 Pattern & YAGNI Audit\nPASS or REVISE (max 1 Loki loop)"]
    P3 -- "Tier S" --> G2{"G2 (Borr)\nLLD & Slices"}
    P3O -- "REVISE (<=1 loop)" --> P3
    P3O -- "PASS" --> G2
    G2 -- "Approve" --> P4["Phase 4: Implementation & Slice Tests\nThor: Feature N + verify-gates --slice"]
    P4 --> G3{"G3.N (Borr)\nSlice Sign-Off"}
    G3 -- "More slices" --> P4
    G3 -- "All slices done" --> P5["Phase 5: Code Review & QA\nLoki (Pass 1) -> Odin (Pass 2) Delta Review"]
    P5 --> G4{"G4 (Borr)\nBlockers / Waivers"}
    G4 -- "Fix (<=1 auto)" --> P4
    G4 -- "Both LGTM" --> P6["Phase 6: E2E Verification & Local Deploy\nThor: run-e2e-flow.sh + changelist.md"]
    P6 --> G5{"G5 (Borr)\nFinal CL & Proof"}
    G5 -- "Approve" --> P7a["Phase 7a: Release Prep (Local Git)\nThor: Branch + Exact Staged Files"]
    P7a --> G6{"G6 (Borr)\nBranch & Commits"}
    G6 -- "Approve" --> P7b["Phase 7b: Commit & PR Draft\nThor: Local Commit + PR Body"]
    P7b --> G7{"G7 (Borr)\ngit push / PR"}
    G7 -- "Errors in execution-log.md" --> P8["Phase 8: Retrospective & Improvement\nJanus: agent-improvement-plan.md (0 edits)"]
    G7 -- "Clean run (0 errors)" --> Done["Done"]
    Err["Abort / Escalation\nwith Logged Errors"] -. "Norns triggers" .-> P8
    P8 --> G8{"G8 (Borr)\nAccept IMP-N?"}
    G8 -- "Approve" --> P8b["Janus Applies Approved IMPs\n+ verify-gates --quick"] --> Done
    G8 -- "Decline" --> Done
```

> **Norns Cross-Cutting Spine**: At **`G0`**, Norns first lists all default flow steps (`hld`, `lld`, `coding`, `code-review`, `coverage`, `bruno`, `local-deploy`, `git-commit-pr`, `retrospective`) and opens an interactive `ask_question` multi-select form for **Borr (The Creator of All)** to pick which steps to incorporate. Deselected steps are recorded in `execution-log.md` (`skipped_flow`) and bypassed cleanly; every selected step remains fail-closed (`gate_status: APPROVED`) and collects Borr's decision via an interactive `ask_question` form (never asking Borr to type approvals in chat). Norns also logs all tool/test failures, `[BLOCKER]`s, and gate revisions into `execution-log.md` and invokes **Janus** in Phase 8 when `retrospective` is selected and errors exist.

## Role & Responsibility Matrix
| Agent / Role | Owned SDLC Phases | Write Scope | Hard Boundary |
| :--- | :--- | :--- | :--- |
| **Norns** (Orchestrator) | Phase 1 (`G0`), all gate handoffs (`G0–G8`), error capture | `execution-log.md`, `gate_status` updates | Never writes HLD, LLD, code, or reviews; strictly sequential |
| **Odin** (Staff L6+) | Phase 2 HLD (`G1`), Phase 3 LLD Pattern Audit (`G2`, Tier `M`/`L`), Phase 5 Pass 2 Review (`G4`) | `docs/design/<slug>/` only | Zero production/test code; refuses Stage 1 without `G0` |
| **Loki** (SDE3 L5) | Phase 3 LLD, Pattern Table & Plan (`G2`), Phase 5 Pass 1 Review (`G4`) | `docs/design/<slug>/` only | Zero production/test code; no speculative patterns (`Direct SOLID Service` default) |
| **Thor** (Dev L4) | Phase 4 Slices (`G3.N`), Phase 6 E2E/CL (`G5`), Phase 7 Git (`G6`/`G7`) | Active `Feature N` files + `changelist.md` | Locked patterns + minimal Clean Code; one slice/cycle; no commit `<G6` or push `<G7` |
| **Janus** (Improver) | Phase 8 Retrospective & Improvement (`G8`) | `agent-improvement-plan.md` *(Phase 1)*; accepted `.agents/` files *(Phase 2)* | Zero unapproved edits; preserves Odin/Loki/Thor/Norns roles |
| **Borr** (The Creator of All) | Final authority on every gate (`G0–G8`) | Approvals (`APPROVED` / `REVISE` / `DECLINED`) | Fail-closed: workflow halts until explicit Borr sign-off |

## Tier Fast-Track Matrix
| Tier | Scope | SDLC Phases Executed | Gates Hit |
| :-: | :--- | :--- | :--- |
| **S** | `<= 2` files; no wire/DB/auth change | Phases 1, 3 *(15-line mini-spec)*, 4 *(1 slice)*, 5 *(combined review)*, 6, 7 *(+ 8 if errors)* | `G0, G2, G3.1, G5, G6, G7` *(+ `G8`)* |
| **M** | 1 endpoint/slice; additive schema/index/DTO | Phases 1, 2 *(lean HLD)*, 3, 4, 5 *(dual review)*, 6, 7 *(+ 8 if errors)* | `G0–G7` *(+ `G8`)* |
| **L** | New domain, breaking change, auth/One-Way Door | All Phases 1–7 *(full HLD/ADRs/STRIDE/FMEA/PRR)* *(+ 8 if errors)* | `G0–G7` *(+ `G8`)* |

## Standard 12-Line Gate Decision Card + Interactive Form (`ask_question`)
Every selected gate (`G0–G8`) displays this card AND immediately invokes **`ask_question`** with selectable options (never asking Borr to type approvals in chat):
```markdown
### 🛑 GATE [N] — [SDLC Phase / Slice]
- **Artifact**: `[clickable link(s)]`
- **Status**: `gate_status: PENDING_BORR` | **Tier**: `[S|M|L]`
- **Summary (<= 3 bullets)**: `[delta / decisions]`
- **Verification**: `verify-gates / run-e2e-flow compact 1-line summary`
- **Risks / Deviations / Open Items**: `[None | item]`
- **Form (`ask_question`)**: `(Recommended) Approve & continue` | `Revise (specify changes)` | `Pause / Abort`
```
*(At `G0`, the form also includes a multi-select question for the 9 default flow steps; at `G8`, options are `(Recommended) Accept all IMPs` | `Accept selected IMP-IDs` | `Revise plan` | `Decline & close`.)*

## SDLC Gate Contracts
| Gate | SDLC Phase | Entry Precondition | Outputs & Verification | Token Optimization |
| :-: | :--- | :--- | :--- | :--- |
| **G0** | 1. Requirements, Planning & Flow Selection | User request | `repo-snapshot.md`, `execution-log.md`, tier, **Borr-selected flow steps**, Goals/Non-Goals, questions | Cached once via `manifest_hash`; skips unselected steps |
| **G1** | 2. System Architecture (HLD) | `G0` approved *(Tier M/L)* | `hld.md`, `adr-*.md` + `verify-gates.sh --quick` | Skipped for Tier `S` |
| **G2** | 3. Detailed Design (LLD) | `G1` approved *(or `G0` Tier S)* | `lld.md` (pattern table + Odin `G2` `PASS` on Tier `M`/`L`), `contract-ledger.md`, `development-plan.md` + `--quick` | Ledger caps handoffs `<= 120` lines; max `1` `G2` loop |
| **G3.N** | 4. Implementation & Slice Tests | `G2` + `G3.(N-1)` approved | Single slice code/tests/spec/Bruno + `verify-gates.sh --slice` | Catches drift after 1 slice; `<= 25` lines |
| **G4** | 5. Code Review & QA | All `G3.N` approved | Fresh-context Loki + Odin `PASS/FAIL` tables + findings | Delta diff from `last_reviewed_sha`; max 1 fix |
| **G5** | 6. E2E Verification & Local Deploy | `G4` resolved, both `LGTM` | `run-e2e-flow.sh` (format, tests, `>=95%` cov, Bruno `ci`, deploy, Bruno `deploy`, teardown) + `changelist.md` | Compact `<= 25`-line proof; logs in `.agents/cache/` |
| **G6** | 7a. Release Prep (Local Git) | `G5` approved | Branch name, exact staged files (exclude unrelated dirty files), commit msgs | Prevents accidental commits |
| **G7** | 7b. Remote Delivery (Push/PR) | `G6` committed locally | Commit SHAs, approval chain (`G0–G6`), PR draft | Zero unconfirmed `git push` |
| **G8** | 8. Retrospective & Improvement | Run end / abort + errors in `execution-log.md` | `agent-improvement-plan.md` (`IMP-1..N`, zero unapproved edits) -> apply approved + `--quick` | Janus reads only implicated files; skipped on clean runs |
