---
feature: <slug>
tier: S | M | L
gate: G2
gate_status: PENDING_BORR
approved_by: null
base_sha: <git-sha>
last_reviewed_sha: <git-sha>
---
# Changelist (CL): [Feature / Change Title]

- **Author**: Thor (L4) | **Trace**: `G0 ✅ | G1 ✅` *(or Tier `S` `G0` mini-spec ✅)*
- **Reviews**: Loki (L5): `[PENDING|LGTM]` | Odin (L6+): `[PENDING|LGTM]` | **G2 Borr**: `[PENDING|APPROVED]`

## 1. Summary & Per-Slice File Map
- **What & Why**: `[<= 3 lines]`
| Slice / Category | File | Action | Purpose |
| :--- | :--- | :-: | :--- |
| `F1` — Prod / Config / Spec / Test / Bruno | `[path]` | `NEW\|MOD\|DEL` | `[summary]` |

## 2. Deterministic Proof (`run-e2e-flow.sh` / `verify-gates.sh`)
| Gate | Command / Check (`last-verified.env` hash or fresh) | Result |
| :--- | :--- | :-: |
| Hygiene / QuickGates | `git status` + tracked Bruno env clean + `AgentConfig` | `[PASS]` |
| Format / Lint | `[formatter cmd or cached <hash8>]` | `[PASS]` |
| Tests & Coverage | `[test cmd + XML % >= 95% or cached <hash8>]` | `[PASS — X/X, XX.X%]` |
| API Spec & Parity | JSON/dup-key + Ctrl <-> OpenAPI <-> Bruno | `[PASS]` |
| Bruno & Local Deploy | `[Bruno CI + fresh DeployStack + Bruno deploy + Teardown]` | `[PASS — X/X reqs]` |

## 3. Risk, Compat, Rollback & CVE Check
- `[Additive compat | fail-closed auth/BOLA/CRLF-safe logs | 0 Crit/High CVEs | revert steps]`

## 4. Parallel Review Log (Phase 3b `Loki || Odin` / Waivers / Resolved Blockers)
- **Loki (L5 — Pass 1)**: `[verdict + resolved [BLOCKER] file:line or None]`
- **Odin (L6+ — Pass 2)**: `[verdict + resolved [BLOCKER] file:line or None]`
- **Waivers / Deferred `[SUGGESTION]`/`[NIT]`**: `[None | list]`

## 5. Gate G2 Sign-Off
- [ ] `gate_status: APPROVED` — Next: `G3` (branch + exact staged file allowlist + commit/push/PR)
