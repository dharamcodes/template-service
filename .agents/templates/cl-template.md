# Changelist (CL) Review Package

## CL: [Feature / Change Title]

- **Author**: Thor (Software Engineer — L4)
- **Design Traceability**: `hld.md` (Human Gate 1 ✅) | `lld.md` & `development-plan.md` (Human Gate 2 ✅)
- **Internal Review Status**: Loki (SDE3 L5): `[PENDING | CHANGES REQUESTED | LGTM]` | Odin (Staff L6+): `[PENDING | CHANGES REQUESTED | LGTM]`
- **Human Gate 3 Status**: `[PENDING — AWAITING HUMAN CL APPROVAL | APPROVED | CHANGES REQUESTED]`
- **Date**: `[YYYY-MM-DD]`

---

## 1. Executive Summary & Feature Traceability
- **What Changed & Why**: [Concise high-signal explanation of the completed features.]
- **Features Delivered**:
  - [x] **Feature 1**: `[Summary + LLD section]`
  - [x] **Feature 2**: `[Summary + LLD section]`

---

## 2. File-by-File Changelist Map
| Category | File Path | Action (`NEW` / `MOD` / `DEL`) | Summary |
| :--- | :--- | :---: | :--- |
| **Production Code** | `[path/to/File]` | `NEW` | `[Concise purpose]` |
| **Config / Indexes** | `[path/to/index-config.yml]` | `MOD` | `[ESR index added]` |
| **API Specs (3-Way Parity)** | `[path/to/api-docs/*.json]` | `MOD` | `[Endpoints & schemas synced]` |
| **Hermetic JUnit Tests** | `[path/to/*Test.java]` | `NEW` | `[Unit + Integration + BVA + BOLA]` |
| **Bruno API Suite** | `[bruno/regression-test/...]` | `NEW` | `[All happy/auth/BOLA/BVA/error scenarios]` |

---

## 3. Automated Quality & Verification Evidence
| Quality Gate | Requirement | Command Executed | Result |
| :--- | :--- | :--- | :---: |
| **Formatting & Linting** | Zero style / compiler warnings | `[formatter command]` | `[PASS]` |
| **Hermetic Unit & IT Suite** | 100% deterministic pass | `[test command]` | `[PASS — X/X tests]` |
| **Coverage Verification** | `>= 95%` line coverage hard gate | `[coverage command]` | `[PASS — XX.X% line]` |
| **API Spec Validation** | Valid JSON & zero duplicate keys | `[spec check]` | `[PASS]` |
| **Bruno API Regression** | All scenarios pass; tracked env files clean | `[bruno command]` | `[PASS — X/X reqs, Y/Y asserts]` |

---

## 4. Risk, Backward Compatibility & Rollback Check
- **Backward Compatibility**: `[Confirmed additive wire/DB/index evolution]`
- **Security & CVE Posture**: `[Fail-closed auth/BOLA verified; CRLF-safe logging; zero Critical/High CVEs]`
- **Rollback Plan**: `[Exact safe revert procedure]`

---

## 5. Dual Internal Code Review Log

### Pass 1 — Loki (SDE3 L5 — LLD, Clean Code & Test Rigor)
- **Verdict**: `[PENDING | LGTM]`
- **Findings Log**:
  - `[None / Resolved [BLOCKER] #1 -> file:line + fix verified]`

### Pass 2 — Odin (Staff L6+ — HLD, ADRs & Architectural Sign-Off)
- **Verdict**: `[PENDING | LGTM]`
- **Findings Log**:
  - `[None / Resolved [BLOCKER] #1 -> file:line + fix verified]`

---

## 6. 🛑 Human Gate 3 — Final Human CL Review & Approval
> **Ready for Human Review only after BOTH Loki (SDE3) and Odin (Staff) record `LGTM` above.**
- [ ] **Human CL Approval**: `[PENDING | APPROVED | CHANGES REQUESTED]` — Notes: `[...]`
- **Next Step Upon Approval**: Stage 5 — Create feature branch + atomic Conventional Commits, then ask for **Human Gate 4** confirmation before `git push`.
