# Multi-Agent Engineering Framework (`.agents/`)

Plug-and-play governance for **Odin (L6+)**, **Loki (L5)**, and **Thor (L4)** optimized for **minimum tokens**, **high implementation accuracy**, and **8 fail-closed Human-in-the-Loop gates (`G0–G7`)**. *(Human-facing overview — not auto-loaded into turns.)*

```text
.agents/
├── README.md                              # Human overview (not auto-loaded)
├── scripts/verify-gates.sh                # Deterministic checks & cached Step 0 snapshot
├── cache/repo-snapshot.md                 # Gitignored Step 0 cache (generated on demand)
├── agents/{odin,loki,thor}.md             # Thin persona routers (write scopes & skill loading)
├── skills/
│   ├── project-context/SKILL.md           # Step 0 snapshot reuse & G0
│   ├── odin-staff-engineer/SKILL.md       # Stage 1 HLD/ADR & Stage 4 Staff delta review
│   ├── loki-sde3-engineer/SKILL.md        # Stage 2 LLD/Ledger/Plan & Stage 4 SDE3 delta review
│   ├── thor-developer/SKILL.md            # Stage 3 slice loop (G3.N), CL (G5), Git (G6/G7)
│   ├── clean-code-and-standards/SKILL.md  # Compact Clean Code, SOLID, security & FIRST checklist
│   ├── code-review/SKILL.md               # Evidence-based delta review rubric & G4 guard
│   └── system-design-and-reliability/SKILL.md # Principal design, SLOs, STRIDE, FMEA, PRR
├── templates/                             # Lean YAML-gated templates (hld, adr, lld, contract-ledger, dev-plan, cl, pr)
└── references/                            # On-demand deep manuals (delivery-lifecycle, coding-standards, code-review-guide)
```

## Quick Start
1. Drop `AGENTS.md` and `.agents/` into any repository (add `.agents/cache/` to `.gitignore`).
2. Optional: create `.agents/project-gates.env` to override auto-detected `GATE_FORMAT_CMD`, `GATE_TEST_CMD`, `GATE_COVERAGE_CMD`, or `GATE_BRUNO_CMD`.
3. Run `.agents/scripts/verify-gates.sh --init-snapshot` once at Step 0, then `.agents/scripts/verify-gates.sh --quick|--slice|--full` at each gate.
