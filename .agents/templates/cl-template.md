---
feature: <slug>
tier: S | M | L
gate: G5
gate_status: PENDING_HUMAN
approved_by: null
base_sha: <git-sha>
last_reviewed_sha: <git-sha>
---
# Changelist (CL): [Feature / Change Title]

- **Author**: Thor (L4) | **Trace**: `G0 ✅ | G1 ✅ | G2 ✅ | G3.1..N ✅`
- **Reviews**: Loki (L5): `[PENDING|LGTM]` | Odin (L6+): `[PENDING|LGTM]` | **G5 Human**: `[PENDING|APPROVED]`

## 1. Summary & File Map
- **What & Why**: `[<= 3 lines]`
| Category | File | Action | Purpose |
| :--- | :--- | :-: | :--- |
| Prod / Config / Spec / Test / Bruno | `[path]` | `NEW\|MOD\|DEL` | `[summary]` |

## 2. Deterministic Proof (`verify-gates.sh --full`)
| Gate | Command / Check | Result |
| :--- | :--- | :-: |
| Hygiene / Scope | `git status` + tracked Bruno env clean | `[PASS]` |
| Format / Lint | `[formatter cmd]` | `[PASS]` |
| Tests & Coverage | `[test cmd + XML % >= 95%]` | `[PASS — X/X, XX.X%]` |
| API Spec & Parity | JSON/dup-key + Ctrl <-> OpenAPI <-> Bruno | `[PASS]` |
| Bruno Regression | `[bruno cmd]` | `[PASS — X/X reqs]` |

## 3. Risk, Compat, Rollback & CVE Check
- `[Additive compat | fail-closed auth/BOLA/CRLF-safe logs | 0 Crit/High CVEs | revert steps]`

## 4. Review Log (`G4` Escalations / Waivers / Resolved Blockers)
- **Loki (L5)**: `[verdict + resolved [BLOCKER] file:line or None]`
- **Odin (L6+)**: `[verdict + resolved [BLOCKER] file:line or None]`
- **Waivers / Deferred `[SUGGESTION]`/`[NIT]`**: `[None | list]`

## 5. Gate G5 Sign-Off
- [ ] `gate_status: APPROVED` — Next: `G6` (branch + staged files + commits) -> `G7` (`git push`)
