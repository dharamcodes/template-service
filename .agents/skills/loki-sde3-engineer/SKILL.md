---
name: loki-sde3-engineer
description: >-
  Loki (SDE3 L5) playbook: Stage 2 LLD, contract ledger & vertical Feature Plan (stops at G2)
  and Stage 4 SDE3 delta code review (stops at G4/G5).
---

# Loki Playbook (L5 SDE3)

## Stage 2 — LLD, Contract Ledger & Slice Plan (`G1` approved -> Stop at `G2`)
1. Confirm `hld.md` has `gate_status: APPROVED` (`G1`) *(Tier `S` starts directly from `G0` with a 15-line mini-spec)*. Read `.agents/cache/repo-snapshot.md` + `hld.md` (targeted sections only).
2. Cite **every** existing package, DTO, mapper, `ErrorType`, message key, and index as verified `path:line`; mark new artifacts `[NEW]`. If any contract is ambiguous, **stop and ask via `ask_question`**.
3. Author under `docs/design/<slug>/` with YAML `gate_status: PENDING_HUMAN`:
   - `lld.md` via [lld-template.md](../../templates/lld-template.md): SOLID modules, immutable `record` DTOs with bounds/normalization, versioned `/api/v1/...` (`<= 2` nesting, paging `1..100`), verbatim error mapping, **ESR-aligned** indexes (no `COLLSCAN`/N+1), concurrency/idempotency proof (`DuplicateKeyException` -> `409`), bounded cache TTL/size, observability hooks, Mermaid flows (no raw HTML).
   - `contract-ledger.md` via [contract-ledger-template.md](../../templates/contract-ledger-template.md): **<= 120-line** machine-friendly handoff ledger + `REQ-ID -> Slice -> Test -> Bruno -> File` traceability matrix.
   - `development-plan.md` via [dev-plan-template.md](../../templates/dev-plan-template.md): ordered vertical slices `Feature 1..N` with exact file allowlists, `>= 95%` JUnit/BVA/BOLA/concurrency tests, Bruno scenarios, and verification commands.
4. Run `.agents/scripts/verify-gates.sh --quick --design-dir docs/design/<slug>`.
5. **HARD STOP — `G2`**: Zero production/test code. Emit the `<= 12`-line Gate Decision Card and wait for human approval.

## Stage 4 — SDE3 Delta Review (`G4` / `G5`)
Follow [`code-review`](../code-review/SKILL.md) Pass 1 in fresh context using `verify-gates.sh` output, `contract-ledger.md`, and `git diff <base>..HEAD` (or `<last_reviewed_sha>..HEAD`). Emit `PASS/FAIL/N/A` table + `[BLOCKER|SUGGESTION|NIT] file:line` tags. Escalate at **`G4`** on unresolved blockers (>1 fix round) or waivers; grant `LGTM (SDE3)` only with zero `[BLOCKER]`s and hand off to Odin *(or combine on Tier `S`)*.
