# Plug-and-Play Multi-Agent SDLC Framework (`.agents/`)

Drop-in, project-agnostic engineering governance orchestrated by **Norns (Orchestrator)** across **Odin (Staff L6+)**, **Loki (SDE3 L5)**, **Thor (Dev L4)**, and **Janus (Agent Improver)** — optimized for **minimum token usage**, **high implementation accuracy**, and **4 balanced fail-closed Borr (The Creator of All) approval gates (`G0–G3`) + conditional `G4`**.

*(Borr-facing guide — not auto-loaded into agent turns. Project name, stack, test commands, and packages are discovered dynamically at Step 0; nothing is hardcoded to any repository.)*

---

## 1. Framework Structure

```text
.agents/
├── README.md                              # This guide (Borr-facing, not auto-loaded)
├── skills.json                            # Registers .agents/skills/common for discovery
├── scripts/
│   ├── verify-gates.sh                    # Deterministic checks (--quick|--slice|--full|--release|--force|--init-snapshot)
│   └── run-e2e-flow.sh                    # End-of-flow runner (--force, tree-hash cache, >=95% cov, Bruno, deploy, teardown)
├── cache/
│   ├── repo-snapshot.md                   # Gitignored Step 0 cache (dynamically detects project name, stack & tooling)
│   └── last-verified.env                  # Gitignored SHA-256 worktree step cache (FORMAT/TEST/COVERAGE/BRUNO_CI hashes)
├── agents/{norns,odin,loki,thor,janus}.md # Thin persona routers (write scopes & skill loading)
├── skills/
│   ├── common/                            # Deduplicated shared skills across agents
│   │   ├── project-context/SKILL.md       # Step 0 snapshot reuse, grounding & Gate Decision Card
│   │   ├── design-patterns/SKILL.md       # GoF/enterprise pattern matrix, SOLID mapping, YAGNI & anti-sloppiness bounds
│   │   ├── engineering-standards/SKILL.md # Merged Clean Code, SOLID, Security/STRIDE, Perf, Observability & FIRST >=95%
│   │   └── code-review/SKILL.md           # Evidence-based parallel delta review rubric & G2 escalation guard
│   ├── norns-orchestrator/SKILL.md        # 4-gate SDLC orchestration (G0–G3 + conditional G4), parallel review & error log
│   ├── odin-staff-architect/SKILL.md      # Phase 2a separate HLD/ADR + G1 pattern audit (M/L) & Phase 3b Pass 2 review
│   ├── loki-sde3-engineer/SKILL.md        # Phase 2b LLD (pattern table)/Ledger/Plan (G1) & Phase 3b Pass 1 delta review
│   ├── thor-developer/SKILL.md            # Phase 3a warm-session slices, Phase 3c E2E/CL (G2) & Phase 4 SCM release (G3)
│   └── janus-agent-improver/SKILL.md      # Phase 5 conditional retrospective (ERR > 0 only) & improvement plan (G4)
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

## 3. How to Use the 4-Gate Agentic SDLC Flow

You interact with **Norns** (the Orchestrator). At **Gate 0 (`G0`)**, Norns **first lists all 9 default SDLC flow steps** and opens an interactive **`ask_question` form** for **Borr** to select which steps to incorporate (`hld`, `lld`, `coding`, `code-review`, `coverage`, `bruno`, `local-deploy`, `git-commit-pr`, `retrospective`). Any unselected step is recorded in `execution-log.md` and **skipped**; active phases consolidate internal agent handoffs so you only stop at **4 high-value decision boundaries (`G0–G3`)** plus **conditional `G4`** when `ERR > 0`.

| Phase | Flow Keys | Gate | Default | What Happens | Your Action (via Form) |
| :--- | :--- | :-: | :-: | :--- | :--- |
| **1. Scope, Tier & Flow Selection** | `planning` | **G0** | **Always** | **Norns** loads `repo-snapshot.md`, classifies Tier (`S`/`M`/`L`), **opens a multi-select form of all 9 default flow steps**, lists Goals/Non-Goals & open questions (embedding a `<= 15`-line mini-spec on Tier `S`), and initializes `execution-log.md`. | **Pick flow steps & select `Approve & continue`**. |
| **2. Unified Architecture & Detailed Design** | `hld`, `lld` | **G1** | ON *(M/L)* / OFF *(S)* | **Odin (L6+)** writes separate `hld.md` (+ `adr-*.md` on `L`) -> **0-stop handoff** -> **Loki (L5)** writes `lld.md` (Pattern & SOLID table), `contract-ledger.md`, and `development-plan.md` -> **Odin** runs pre-coding Pattern & YAGNI Audit (`<= 1` loop) + `--quick`. | Review `hld.md` + `lld.md` + Ledger + Slice Plan together & select **`Approve & continue`** or **`Revise`**. |
| **3. Autonomous Build, Parallel Review & E2E** | `coding`, `code-review`, `coverage`, `bruno`, `local-deploy` | **G2** | ON | **3a**: **Thor (L4)** implements `Feature 1..N` in one warm session, running `verify-gates.sh --slice` per slice (escalating early only on `> 1` fail or drift). **3b**: **Loki** & **Odin** run delta reviews **in parallel** (`<= 1` auto-fix; combined on `S`). **3c**: **Thor** runs `run-e2e-flow.sh` (reusing unchanged tree hashes) + writes `changelist.md`. | Review slice diffs, dual `LGTM` scorecards, E2E proof & `changelist.md`; select **`Approve & continue`**. |
| **4. Release — Commit, Push & PR** | `git-commit-pr` | **G3** | ON | **Thor** proposes topic branch, **exact staged file allowlist** (protecting unrelated dirty files), Conventional Commit(s), and PR draft before any `git commit` or `git push`. | Select **`Commit, push & create PR`**, **`Commit locally only`**, **`Revise`**, or **`Skip Git actions`**. |
| **5. Conditional Retrospective** | `retrospective` | **G4** | Auto *(only if `ERR > 0`)* | **Auto-skipped (`0` stops) when `ERR == 0`**. If `ERR > 0` in `execution-log.md` and `retrospective` is selected, **Janus** drafts `agent-improvement-plan.md` (`IMP-1..N`, zero edits). | Select **`Accept all IMPs`**, **`Accept selected IMP-IDs`**, **`Revise plan`**, or **`Decline & close`**. |

For the full Mermaid workflow diagram and gate contracts, see [delivery-lifecycle.md](./references/delivery-lifecycle.md).

---

## 4. Tutorial: How to Give Requirements to the Flow

Better inputs at **G0** prevent rework at **G1–G3** and keep token usage minimal. Include these 5 ingredients:

1. **Problem & Goal (1–2 sentences)**: What user or business outcome should exist when done?
2. **Scope & Suggested Tier** *(chosen at `G0` to scale design depth and token usage to task risk)*:

   | Tier | Meaning | When to Use | What Runs in the 4-Gate SDLC Flow |
   | :-: | :--- | :--- | :--- |
   | **`S`** | **Small / Fast-Track** | `<= 2` files; bugfix, typo, minor refactor; **no** API, DB, or auth changes | Embeds `<= 15`-line mini-spec at `G0` (skips `G1`); warm slice + combined review + E2E/CL (`G2`); Git Commit/Push/PR (`G3`) |
   | **`M`** | **Medium** *(standard feature)* | **1 new endpoint or vertical slice**; additive DTO, schema, or index change; reversible (**Two-Way Door**) decisions | **Lean** Odin `hld.md` -> 0-stop handoff -> Loki `lld.md`/Ledger/Plan + Odin `G1` pattern audit (`G1`) -> Thor warm slices + parallel `Loki \|\| Odin` review + E2E/CL (`G2`) -> Git Commit/Push/PR (`G3`) |
   | **`L`** | **Large / High-Risk** | **New domain**, breaking API/schema change, auth/security redesign, or irreversible (**One-Way Door**) migration | **Full** Odin `hld.md` + ADRs + QPS/latency math + SLOs + STRIDE + FMEA + PRR -> 0-stop handoff -> Loki `lld.md`/Ledger/Plan + Odin `G1` pattern audit (`G1`) -> Thor warm slices + parallel `Loki \|\| Odin` review + E2E/CL (`G2`) -> Git Commit/Push/PR (`G3`) |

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
Act as Norns (Orchestrator) and run the 4-Gate SDLC delivery workflow (G0–G3, plus conditional G4 on errors) for this repository.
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

Start at Phase 1 (G0): present the snapshot summary, confirmed tier, the 9-step default flow checklist for me to select/skip steps, Goals/Non-Goals, and any open questions, then stop for my approval before invoking any downstream agent.
```

### B. Fast-Track Small Change / Bugfix Prompt (Tier `S`)

```text
Act as Norns (Orchestrator) and run a Tier S workflow (G0 -> G2 -> G3) for this repository.
Load the project context dynamically from `.agents/cache/repo-snapshot.md`.

### Bug / Small Change
<Short description of the bug or small change>

### Expected Behavior & Reproduction
- Current: <What happens now>
- Expected: <What should happen>
- Scope: <= 2 files, no wire/DB/auth contract changes

### Acceptance Criteria
- <Unit test covering the fix + existing test/coverage/Bruno gates green>

Start at G0 (including the <= 15-line mini-spec and flow checklist) and stop for my approval before proceeding to G2.
```

### C. Interactive Gate Approval Form (`ask_question`)

At every active gate (`G0–G3`, plus `G4` if `ERR > 0`), **Norns** displays the Gate Decision Card and automatically opens an **interactive option form** (`ask_question`) so you click an option instead of typing in chat:
- **`G0` (Flow Selection & Scope)**: Multi-select form for the 9 default SDLC steps + approval options (`(Recommended) Approve & continue`, `Revise (specify changes)`, `Pause / Abort`).
- **`G1–G2` (Unified Design `G1`, Build + Parallel Review + E2E `G2`)**: `(Recommended) Approve & continue` · `Revise (specify changes)` *(or use `Other` to describe revisions)* · `Pause / Abort`.
- **`G3` (Release — Commit, Push & PR)**: `(Recommended) Commit, push & create PR` · `Commit locally only (no push)` · `Revise branch / files / message` · `Skip Git actions`.
- **`G4` (Conditional Janus Improvement Plan — only when `ERR > 0`)**: `(Recommended) Accept all IMPs` · `Accept selected IMP-IDs` *(specify IDs via `Other`)* · `Revise plan` · `Decline & close`.

---

## 6. Verification Scripts Reference & Tree-Hash Deduplication

Both verification scripts persist deterministic SHA-256 worktree hashes (`HEAD` + `git diff --binary HEAD` + sorted untracked non-ignored files excluding `.agents/cache/`) in **`.agents/cache/last-verified.env`** (`FORMAT_HASH`, `TEST_HASH`, `COVERAGE_HASH`, `BRUNO_CI_HASH`, `UPDATED_AT`). When `Format`, `Test`/`Tests`, `Coverage`, or `Bruno`/`BrunoCI` already passed on the exact current worktree hash, subsequent `--slice`, `--full`, or `run-e2e-flow.sh` invocations emit `[PASS] <Step> | cached (unchanged tree <hash8>)` in milliseconds instead of re-running redundant Gradle/test suites. `QuickGates` (`--quick`), `DeployStack`, `BrunoDeploy`, and `Teardown` **always run fresh**; pass **`--force`** anytime to bypass `last-verified.env` and execute cold checks.

| Command | When to Run | What It Checks (`<= 25`-line output) |
| :--- | :--- | :--- |
| `.agents/scripts/verify-gates.sh --init-snapshot` | Phase 1 (`G0`) or when manifests change | Dynamically generates `.agents/cache/repo-snapshot.md` (`<= 58L`: stack, commands, Exemplar Anchors, capped packages) |
| `.agents/scripts/verify-gates.sh --quick [--design-dir DIR]` | Phases 2 & 5 (`G1`, `G4`) | **Always fresh**: hygiene, snapshot freshness, API spec JSON/dup-keys, 3-way parity, diff-lint, Mermaid HTML + soft doc line-budget `WARN`s, `AgentConfig` |
| `.agents/scripts/verify-gates.sh --slice --test-filter <Pattern> [--design-dir DIR]` | Phase 3a inner-loop test iteration | `--quick` + `Format` + targeted test `<Pattern>` (`^[A-Za-z0-9_.*$#:-]+$`, logged to `.agents/cache/TestFilter.log`, `<= 15L` stdout, **preserves `TEST_HASH`**) |
| `.agents/scripts/verify-gates.sh --slice [--force] [--design-dir DIR]` | Phase 3a (after each `Feature N`) | `--quick` (fresh) + `Format` & full `Test` *(writes/reuses `FORMAT_HASH` & `TEST_HASH` in `last-verified.env` unless `--force`)* |
| `.agents/scripts/verify-gates.sh --prepare-review [--design-dir DIR] [--base REF]` | Phase 3b (before `Loki \|\| Odin` review) | Writes bounded `.agents/cache/review-packet.md` (`--quick` summary + dirty/untracked files + `git diff --stat` + filtered `--unified=3` diff capped at `600L`; `<= 5L` stdout) |
| `.agents/scripts/verify-gates.sh --full [--force] [--skip-coverage] [--skip-bruno] [--design-dir DIR]` | Standalone full CI check | `--slice` + `>= 95%` `Coverage` + `Bruno` `ci` *(honors `--skip-*` & `COVERAGE_HASH`/`BRUNO_CI_HASH` cache unless `--force`)* |
| `.agents/scripts/run-e2e-flow.sh [--force] [--skip-coverage] [--skip-bruno] [--skip-deploy] [--design-dir DIR]` *(or `verify-gates.sh --release [--force]`)* | Phase 3c (before `G2`) | Full end-of-flow: `QuickGates` (fresh) -> `Format`/`Tests`/`Coverage`/`BrunoCI` (cached if tree unchanged) -> `DeployStack` -> `BrunoDeploy` -> `Teardown` (always fresh) |
