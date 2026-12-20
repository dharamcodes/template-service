# Pull Request Summary

> Prefer `.github/pull_request_template.md` when present and preserve `<!-- CI-GATES:START -->`..`<!-- CI-GATES:END -->` markers.

- **Design Docs**: `docs/design/<slug>/{hld,lld,contract-ledger,development-plan,changelist}.md`
- **Summary**: `[Problem, solution & rollback safety]`
- **Slices**: `[x] F1: ...` | `[x] F2: ...`

## Verification (`verify-gates.sh --full`)
| Gate | Result |
| :--- | :-: |
| Format / Lint | `[PASS]` |
| Hermetic Tests & `>= 95%` Coverage | `[PASS — XX.X%]` |
| 3-Way Parity (Code <-> Spec <-> Bruno) | `[PASS]` |
| Bruno Regression (env clean) | `[PASS]` |

## Approval Chain (`G0–G6`)
- [x] `G0` Snapshot/Tier · `G1` HLD/ADR · `G2` LLD/Ledger/Plan · `G3.1..N` Slices · `G4/G5` Loki+Odin `LGTM` + Human CL · `G6` Branch/Commits
