# Plug-and-Play Multi-Agent SDLC Framework (`.agents/`)

Drop-in, project-agnostic engineering governance orchestrated sequentially by **Norns (Orchestrator)** across **Odin (Staff L6+)**, **Loki (SDE3 L5)**, **Thor (Dev L4)**, and **Janus (Agent Improver)** — optimized for **minimum token usage**, **high implementation accuracy**, and **fail-closed Borr (The Creator of All) approval gates (`G0–G8`)**.

*(Borr-facing guide — not auto-loaded into agent turns. Project name, stack, test commands, and packages are discovered dynamically at Step 0; nothing is hardcoded to any repository.)*

---

## 1. Framework Structure

```text
.agents/
├── README.md                              # This guide (Borr-facing, not auto-loaded)
├── skills.json                            # Registers .agents/skills/common for discovery
├── scripts/
│   ├── verify-gates.sh                    # Deterministic checks (--quick|--slice|--full|--release|--init-snapshot)
│   └── run-e2e-flow.sh                    # End-of-flow runner: tests, >=95% cov, Bruno CI, local deploy, Bruno deploy, teardown
├── cache/repo-snapshot.md                 # Gitignored Step 0 cache (dynamically detects project name, stack & tooling)
├── agents/{norns,odin,loki,thor,janus}.md # Thin persona routers (write scopes & skill loading)
├── skills/
│   ├── common/                            # Deduplicated shared skills across agents
│   │   ├── project-context/SKILL.md       # Step 0 snapshot reuse, grounding & Gate Decision Card
│   │   ├── design-patterns/SKILL.md       # GoF/enterprise pattern matrix, SOLID mapping, YAGNI & anti-sloppiness bounds
│   │   ├── engineering-standards/SKILL.md # Merged Clean Code, SOLID, Security/STRIDE, Perf, Observability & FIRST >=95%
│   │   └── code-review/SKILL.md           # Evidence-based delta review rubric & G4/G5 guard
│   ├── norns-orchestrator/SKILL.md        # Sequential SDLC orchestration (G0–G8), error capture & Janus trigger
│   ├── odin-staff-architect/SKILL.md      # Phase 2 HLD/ADR/PRR, Phase 3 G2 pattern audit (M/L) & Phase 5 Staff review
│   ├── loki-sde3-engineer/SKILL.md        # Phase 3 LLD (pattern table)/Ledger/Plan & Phase 5 SDE3 delta review
│   ├── thor-developer/SKILL.md            # Phase 4 locked-pattern minimal slices (G3.N), Phase 6 E2E/CL (G5), Phase 7 Git (G6/G7)
│   └── janus-agent-improver/SKILL.md      # Phase 8 retrospective error analysis & improvement plan (G8)
├── templates/                             # Lean YAML-gated templates (hld, adr, lld, contract-ledger, dev-plan, cl, pr, execution-log, improvement-plan)
└── references/                            # On-demand deep manuals (delivery-lifecycle, coding-standards, code-review-guide)
```

---

## 2. Plug-and-Play Setup (Any Repository)

1. **Copy into your repo root**: Copy `AGENTS.md` and `.agents/` into any Git repository (Gradle, Maven, Node, Python, or Go).
2. **Gitignore the cache**: Add `.agents/cache/` to your repository's `.gitignore`.
3. **Dynamic project detection**: Run `.agents/scripts/verify-gates.sh --init-snapshot` once. It automatically detects:
   - `project` name (from `settings.gradle*`, `package.json`, `pyproject.toml`, `go.mod`, `pom.xml`, or the repo folder name — override anytime via `GATE_PROJECT_NAME` in `.agents/project-gates.env`)
   - `stack`, formatter, test runner, coverage floor, API specs, Bruno suites, and CI workflows.
4. **Optional overrides**: Create `.agents/project-gates.env` only if your repo uses custom commands:
   ```bash
   # Optional overrides (auto-detected when omitted)
   # GATE_PROJECT_NAME="my-service"
   # GATE_FORMAT_CMD="./gradlew spotlessCheck --console=plain --quiet"
   # GATE_TEST_CMD="./gradlew test --console=plain --quiet"
   # GATE_COVERAGE_CMD="./gradlew jacocoTestCoverageVerification --console=plain --quiet"
   # GATE_BRUNO_CMD="./regression.sh ci"
   # GATE_DEPLOY_CMD="./deploy/deploy.sh --dev --yes --skip-tests --all"
   # GATE_BRUNO_DEPLOY_CMD="./regression.sh deploy"
   # GATE_TEARDOWN_CMD="./deploy/deploy.sh down all --dev -v"
   ```

---

## 3. How to Use the Agentic SDLC Flow

You interact with **Norns** (the Orchestrator). At **Gate 0 (`G0`)**, Norns **first lists all default SDLC flow steps** and opens an interactive **`ask_question` form** for **Borr** to select/approve which steps to incorporate (`hld`, `lld`, `coding`, `code-review`, `coverage`, `bruno`, `local-deploy`, `git-commit-pr`, `retrospective`). Any step you unselect is recorded in `execution-log.md` and **skipped**; every selected step executes sequentially with a fail-closed Gate Decision Card paired with an **interactive option form** (`ask_question`) — you select an option instead of typing approvals in chat.

| Phase | Flow Key | Gate | Default | What Happens | Your Action (via Form) |
| :--- | :--- | :-: | :-: | :--- | :--- |
| **1. Requirements, Planning & Flow Selection** | `planning` | **G0** | **Always** | **Norns** loads `repo-snapshot.md`, classifies Tier (`S`/`M`/`L`), **opens a multi-select form of all default flow steps**, lists Goals/Non-Goals & open questions, and initializes `execution-log.md`. | **Pick flow steps & select `Approve & continue`** in the form. |
| **2. System Architecture (HLD)** | `hld` | **G1** | ON *(M/L)* / OFF *(S)* | **Odin (L6+)** writes `hld.md` + `adr-*.md` *(zero code; skipped if deselected at `G0`)*. | Review architecture/trade-offs & select **`Approve & continue`** or **`Revise (specify changes)`**. |
| **3. Detailed Design (LLD)** | `lld` | **G2** | ON | **Loki (L5)** writes `lld.md` (with pattern & SOLID decisions), `contract-ledger.md`, and `development-plan.md`; on Tier `M`/`L`, **Odin** runs a pre-coding Pattern & YAGNI Audit (`<= 1` revision loop) *(zero code; skipped if deselected at `G0`)*. | Review contracts, pattern verdict & slice order; select **`Approve & continue`** or **`Revise (specify changes)`**. |
| **4. Implementation & Slice Tests** | `coding` | **G3.N** | ON | **Thor (L4)** implements **one `Feature N` at a time** (test-first, `verify-gates.sh --slice`; omits Bruno if `bruno` deselected) and stops after every slice. | Check diff stat & verification; select **`Approve & continue`** to advance to `Feature N+1`. |
| **5. Code Review & QA** | `code-review` | **G4** | ON | **Loki** (Pass 1) then **Odin** (Pass 2) perform fresh-context delta reviews *(skipped if deselected at `G0`)*. Max 1 autonomous fix round; blockers/waivers escalate to you. | Resolve any escalated blockers/waivers & select **`Approve & continue`**. |
| **6. E2E Verification & Local Deploy** | `coverage`, `bruno`, `local-deploy` | **G5** | ON | **Thor** runs `.agents/scripts/run-e2e-flow.sh` passing `--skip-coverage`, `--skip-bruno`, and/or `--skip-deploy` for any step deselected at `G0`, and finalizes `changelist.md`. | Review final CL & verification proof; select **`Approve & continue`**. |
| **7. Release & SCM Delivery** | `git-commit-pr` | **G6 / G7** | ON | **Thor** proposes branch name, exact staged files, and commit messages (**G6**), then reports commit SHAs & PR draft before any `git push` (**G7**) *(skipped if deselected at `G0`)*. | Select **`Approve & continue`** at `G6` (local commit) and at `G7` (push/PR). |
| **8. Retrospective & Improvement** | `retrospective` | **G8** | ON *(if errors)* | If selected and **Norns** logged errors/blockers/friction in `execution-log.md`, **Janus** drafts `agent-improvement-plan.md` (`IMP-1..N`, zero edits). | Select **`Accept all IMPs`**, **`Accept selected IMP-IDs`**, **`Revise plan`**, or **`Decline & close`**. |

For the full Mermaid workflow diagram and gate contracts, see [delivery-lifecycle.md](./references/delivery-lifecycle.md).

---

## 4. Tutorial: How to Give Requirements to the Flow

Better inputs at **G0** prevent rework at **G1–G4** and keep token usage minimal. Include these 5 ingredients:

1. **Problem & Goal (1–2 sentences)**: What user or business outcome should exist when done?
2. **Scope & Suggested Tier** *(chosen at `G0` to scale design depth and token usage to task risk)*:

   | Tier | Meaning | When to Use | What Runs in the SDLC Flow |
   | :-: | :--- | :--- | :--- |
   | **`S`** | **Small / Fast-Track** | `<= 2` files; bugfix, typo, minor refactor; **no** API, DB, or auth changes | Skips Odin HLD (`G1`); 15-line mini-spec (`G2`); 1 slice (`G3.1`); combined review -> E2E/CL -> Git/Push |
   | **`M`** | **Medium** *(standard feature)* | **1 new endpoint or vertical slice**; additive DTO, schema, or index change; reversible (**Two-Way Door**) decisions | **Lean** Odin HLD (`G1`, concise bounds) -> Loki LLD + Ledger + Slice Plan + Odin `G2` pattern audit (`G2`) -> Thor slices (`G3.N`) -> dual review -> E2E/Deploy (`G5`) -> Git/Push (`G6`/`G7`) |
   | **`L`** | **Large / High-Risk** | **New domain**, breaking API/schema change, auth/security redesign, or irreversible (**One-Way Door**) migration | **Full** Odin HLD + ADRs + QPS/latency math + SLOs + STRIDE + FMEA + PRR (`G1`) -> Loki LLD + Ledger + Plan + Odin `G2` pattern audit (`G2`) -> Thor slices (`G3.N`) -> dual review -> E2E/Deploy (`G5`) -> Git/Push (`G6`/`G7`) |

   *Rule of thumb*: Pick **`M`** for everyday feature additions (new endpoint, filter, additive field); pick **`L`** when a mistake would be hard/costly to undo (auth/RBAC, new domain, breaking migration).
3. **Functional Requirements & Acceptance Criteria**: Numbered bullets (`REQ-1`, `REQ-2`, ...) with exact expected behavior, edge cases, and status codes if applicable.
4. **Non-Goals (YAGNI)**: Explicitly state what to leave out so agents don't over-engineer.
5. **Constraints / References**: Performance targets, auth/RBAC rules, compatibility constraints, or existing files/endpoints to follow.

### Example Requirement Walkthrough
- **Weak prompt** *(triggers extra Q&A turns)*: `"Add rate limiting to our API."`
- **Strong prompt** *(clears G0 in 1 turn)*:
  - **Goal**: Protect public auth endpoints from brute-force bursts.
  - **Tier**: `M`
  - **Requirements**: `REQ-1` Limit `POST /api/v1/auth/login` to 10 req/min per IP + email key; `REQ-2` Return `429 Too Many Requests` using the repo's standard error catalog and `Retry-After` header; `REQ-3` Add unit + Bruno tests.
  - **Non-Goals**: No distributed Redis cluster yet; in-memory bounded cache only.
  - **Constraints**: Zero breaking changes to existing login response schema; maintain `>= 95%` test coverage.

---

## 5. Copiable Prompts

### A. Full Feature / Enhancement Prompt (Tier `M` or `L` — Starts with Norns)

```text
Act as Norns (Orchestrator) and run the SDLC delivery workflow (G0–G8) for this repository.
Load the project context dynamically from `.agents/cache/repo-snapshot.md` (refresh via `.agents/scripts/verify-gates.sh --init-snapshot` if missing or stale).

### Feature / Task
<One-line title of the feature or change>

### Goal (Working Backwards)
<1-2 sentences describing the problem and desired outcome>

### Suggested Tier
<M | L>

### Requirements & Acceptance Criteria
- REQ-1: <Expected behavior, inputs, outputs, error cases>
- REQ-2: <Security, validation, pagination, or idempotency expectations>
- REQ-3: <Tests / API spec / Bruno regression expectations>

### Non-Goals (Out of Scope / YAGNI)
- <Explicitly list what NOT to build or refactor>

### Constraints & References (Optional)
- <Existing files, endpoints, SLAs, backward-compatibility rules, or leave "Follow repo conventions">

Start at Phase 1 (G0): present the snapshot summary, confirmed tier, the full default flow checklist for me to select/skip steps, Goals/Non-Goals, and any open questions, then stop for my approval before invoking any downstream agent.
```

### B. Fast-Track Small Change / Bugfix Prompt (Tier `S`)

```text
Act as Norns (Orchestrator) and run a Tier S workflow for this repository.
Load the project context dynamically from `.agents/cache/repo-snapshot.md`.

### Bug / Small Change
<Short description of the bug or small change>

### Expected Behavior & Reproduction
- Current: <What happens now>
- Expected: <What should happen>
- Scope: <= 2 files, no wire/DB/auth contract changes

### Acceptance Criteria
- <Unit test covering the fix + existing test/coverage/Bruno gates green>

Start at G0 and stop for my approval before proceeding.
```

### C. Interactive Gate Approval Form (`ask_question`)

At every selected gate (`G0–G8`), **Norns** displays the Gate Decision Card and automatically opens an **interactive option form** (`ask_question`) so you click an option instead of typing in chat:
- **`G0` (Flow Selection & Scope)**: Multi-select form for the 9 default SDLC steps + approval options (`(Recommended) Approve & continue`, `Revise (specify changes)`, `Pause / Abort`).
- **`G1–G7` (Design, Slices, Review, E2E, Git/PR)**: `(Recommended) Approve & continue` · `Revise (specify changes)` *(or use the form's `Other` field to describe revisions)* · `Pause / Abort`.
- **`G8` (Janus Improvement Plan)**: `(Recommended) Accept all IMPs` · `Accept selected IMP-IDs` *(specify IDs via `Other`)* · `Revise plan` · `Decline & close`.

---

## 6. Verification Scripts Reference

| Command | When to Run | What It Checks (`<= 25`-line output) |
| :--- | :--- | :--- |
| `.agents/scripts/verify-gates.sh --init-snapshot` | Phase 1 (`G0`) or when manifests change | Dynamically generates `.agents/cache/repo-snapshot.md` (project name, stack, commands, packages) |
| `.agents/scripts/verify-gates.sh --quick [--design-dir DIR]` | Phases 2, 3, 8 (`G1`, `G2`, `G8`) | Hygiene, snapshot freshness, API spec JSON/dup-keys, 3-way parity, diff-lint, Mermaid/gate YAML, `AgentConfig` |
| `.agents/scripts/verify-gates.sh --slice [--design-dir DIR]` | Phase 4 (`G3.N`) after each slice | `--quick` + formatter + test suite |
| `.agents/scripts/verify-gates.sh --full [--skip-coverage] [--skip-bruno] [--design-dir DIR]` | Phase 4 Exit / Phase 5 (`G4`) | `--slice` + `>= 95%` coverage gate + Bruno `ci` *(honors `--skip-*` flags)* |
| `.agents/scripts/run-e2e-flow.sh [--skip-coverage] [--skip-bruno] [--skip-deploy] [--design-dir DIR]` *(or `--release`)* | Phase 6 (before `G5`) | Full end-of-flow: `--quick` -> format -> tests -> coverage -> Bruno `ci` -> local deploy -> Bruno `deploy` -> teardown *(skips deselected steps)* |
