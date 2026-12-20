# 8-Gate Every-Step HITL Delivery Lifecycle

Deterministic workflow across **Odin (Staff L6+)**, **Loki (SDE3 L5)**, **Thor (Dev L4)**, and the **Human** with **fail-closed Human-in-the-Loop gates on every step (`G0–G7`)**. *(Human-facing reference — not auto-loaded into every turn.)*

```mermaid
flowchart TD
    Req["Requirement"] --> S0["Step 0: Cached Snapshot\n+ Tier (S/M/L)"]
    S0 --> G0{"G0 (Human)"}
    G0 -- "Approve" --> S1["Stage 1: Odin\nHLD + ADRs (0 code)"]
    G0 -- "Tier S" --> S2
    S1 --> G1{"G1 (Human)"}
    G1 -- "Approve" --> S2["Stage 2: Loki\nLLD + Ledger + Plan (0 code)"]
    S2 --> G2{"G2 (Human)"}
    G2 -- "Approve" --> S3["Stage 3: Thor\nFeature N + verify-gates --slice"]
    S3 --> G3{"G3.N (Human)"}
    G3 -- "More slices" --> S3
    G3 -- "All done" --> S4["Stage 4: Loki + Odin\nDelta Evidence Review"]
    S4 --> G4{"G4 (Human)\nBlockers/Waivers"}
    G4 -- "Fix (<=1 auto)" --> S3
    G4 -- "Approve" --> G5{"G5 (Human)\nFinal CL"}
    G5 -- "Approve" --> S5["Stage 5a: Prepare Branch\n& Stage Exact Files"]
    S5 --> G6{"G6 (Human)\nBranch + Commits"}
    G6 -- "Approve" --> S5b["Commit Locally"]
    S5b --> G7{"G7 (Human)\ngit push / PR"}
```

## Standard 12-Line Gate Decision Card
```markdown
### 🛑 GATE [N] — [Stage / Slice]
- **Artifact**: `[clickable link(s)]`
- **Status**: `gate_status: PENDING_HUMAN` | **Tier**: `[S|M|L]`
- **Summary (<= 3 bullets)**: `[delta / decisions]`
- **verify-gates.sh**: `Hygiene: PASS | Format: PASS | Tests: X/X | Cov: XX.X% | Parity: PASS | Lint: PASS`
- **Risks / Deviations / Open Items**: `[None | item]`
- **Options**: `Approve & continue` | `Revise (specify)` | `Pause / Abort`
```

## Gate Contracts
| Gate | Entry Precondition | Outputs | Token Optimization |
| :-: | :--- | :--- | :--- |
| **G0** | User request | `.agents/cache/repo-snapshot.md`, tier, Goals/Non-Goals, questions | Step 0 cached once via `manifest_hash` |
| **G1** | `G0` approved (Tier `M`/`L`) | `hld.md`, `adr-*.md` | Skip for Tier `S` |
| **G2** | `G1` approved (or `G0` Tier `S`) | `lld.md`, `contract-ledger.md`, `development-plan.md` | Ledger caps downstream handoffs <=120 lines |
| **G3.N** | `G2` + `G3.(N-1)` approved | Single slice code/tests/spec/Bruno + `verify-gates.sh --slice` | Catches drift after 1 slice; <=25-line output |
| **G4** | All `G3.N` approved | Fresh-context Loki + Odin `PASS/FAIL` tables + findings | Delta diff from `last_reviewed_sha`; max 1 auto fix |
| **G5** | `G4` resolved, both `LGTM` | Finalized `changelist.md` + `verify-gates.sh --full` | Zero duplicate essays |
| **G6** | `G5` approved | Branch name, exact staged files (exclude unrelated dirty files), commit msgs | Prevents accidental commits |
| **G7** | `G6` committed locally | Commit SHAs, approval chain (`G0–G6`), PR draft | Zero unconfirmed `git push` |
