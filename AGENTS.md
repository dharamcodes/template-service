# Multi-Agent Governance (4-Gate HITL)

**Norns** runs **Odin(L6+)**, **Loki(L5)**, **Thor(L4)** & **Janus** across **Borr** gates `G0-G3` (+`G4` if `ERR>0`): [norns](.agents/skills/norns-orchestrator/SKILL.md).

## Token & Accuracy Laws
1. **Step 0**: Read `.agents/cache/repo-snapshot.md`; `--init-snapshot` only if missing/STALE.
2. **Batch**: Role-scoped parallel I/O (`<=3` turns LLD/slice, `<=2` review); range-read `>150L`.
3. **Gates**: `.agents/scripts/verify-gates.sh` (`--quick|--slice|--test-filter|--prepare-review|--full`) & `run-e2e-flow.sh`.
4. **Handoffs**: Pass `contract-ledger.md`, paths & `review-packet.md`; replies `<=20L`.
5. **Ground**: Cite `path:line` or `[NEW]` (YAGNI); `ask_question` on ambiguity.
6. **Models**: `inherit` for HLD/LLD/audit/code/review; `flash` only if `G0` `aux_model_opt_in: true` (scout/CL/PR).

## Tiers & Gates
- **Tiers**: **`S`**(`<=2` files, no API/DB/auth): `G0` spec->`G2..G3`. **`M`**(1 slice): `hld`->`lld`/Ledger/Plan+audit(`G1`)->slices+`Loki||Odin`+E2E(`G2`)->`G3`. **`L`**(breaking/auth/1-Way): `hld`/ADR/STRIDE->`G1..G3`.
- **Gates**: `G0` multi-selects 9 steps into `execution-log.md`. `G0-G3` (+`G4` if `ERR>0`, skip if `0`) are fail-closed: show `<=12L` card + `ask_question` (no chat approvals).
- **Direct Fix**: 1-step ops/typo/config runs directly with format, tests, dirty-file safety & `G3` `ask_question`.
