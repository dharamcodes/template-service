# Pull Request Summary

> **Note**: If the repository defines `.github/pull_request_template.md`, use that template first and preserve all automated CI comment markers (such as `<!-- CI-GATES:START -->` ... `<!-- CI-GATES:END -->`).

## Summary
- **Design & Review Docs**: `docs/design/<feature-slug>/{hld,lld,development-plan,changelist}.md`
- **Problem & Solution**: [Concise explanation of what changed and why.]
- **Rollback & Compatibility**: [Confirm additive backward-compatible contracts and safe rollback steps.]

---

## Features Delivered
- [x] Feature 1: `[Summary]`
- [x] Feature 2: `[Summary]`

---

## Verification & Quality Gates
| Gate | Requirement | Result |
| :--- | :--- | :---: |
| **Formatting & Linting** | Zero style or compiler warnings | `[PASS]` |
| **Hermetic Unit & Integration Tests** | `>= 95%` JUnit/automated coverage + BVA + BOLA | `[PASS — XX.X%]` |
| **3-Way Contract Parity** | Code <-> API Spec <-> Bruno aligned | `[PASS]` |
| **Bruno API Regression** | All scenarios pass; tracked env files clean | `[PASS]` |

---

## Approval Chain (Dual Review + Human-in-the-Loop)
- [x] **Human Gate 1**: HLD & ADRs approved
- [x] **Human Gate 2**: LLD & Feature Development Plan approved
- [x] **Loki (SDE3 L5)**: `LGTM` against approved LLD & Clean Code
- [x] **Odin (Staff L6+)**: `LGTM` against approved HLD, ADRs & System Invariants
- [x] **Human Gate 3**: Final Changelist (`changelist.md`) approved
