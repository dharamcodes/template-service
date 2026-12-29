# Pull Request Summary

> Prefer `.github/pull_request_template.md` when present and preserve `<!-- CI-GATES:START -->`..`<!-- CI-GATES:END -->` markers.

- **Design Docs**: `docs/design/<slug>/{hld,lld,contract-ledger,development-plan,changelist}.md`
- **Summary**: `[Problem, solution & rollback safety]`
- **Slices**: `[x] F1: ...` | `[x] F2: ...`

## Verification (`run-e2e-flow.sh` / `verify-gates.sh --full`)
| Gate | Result |
| :--- | :-: |
| Format / Lint | `[PASS]` |
| Hermetic Tests & `>= 95%` Coverage | `[PASS — XX.X%]` |
| 3-Way Parity (Code <-> Spec <-> Bruno) | `[PASS]` |
| Bruno Regression & Local Deploy (env clean) | `[PASS]` |

## Approval Chain (`G0–G3`)
- [x] `G0` Scope/Flow · `G1` HLD+LLD+Odin Audit · `G2` Slices+Loki/Odin `LGTM`+E2E/CL · `G3` Release/SCM
