# 5-Stage Human-in-the-Loop (HITL) Delivery Lifecycle

Defines the deterministic execution sequence across **Odin (Staff L6+)**, **Loki (SDE3 L5)**, **Thor (Developer L4)**, and the **Human** with **4 mandatory Human-in-the-Loop gates**.

---

## Lifecycle State Machine

```mermaid
stateDiagram-v2
    [*] --> ContextDiscovery: "Human submits requirement"
    ContextDiscovery --> Stage1_HLD: "Step 0: project-context verified"
    Stage1_HLD --> HumanGate1: "Odin authors HLD + ADRs (zero code)"
    HumanGate1 --> Stage1_HLD: "Human requests HLD revisions"
    HumanGate1 --> Stage2_LLD: "Human approves HLD & ADRs"
    Stage2_LLD --> HumanGate2: "Loki authors LLD + Feature Dev Plan (zero code)"
    HumanGate2 --> Stage2_LLD: "Human requests LLD/Plan revisions"
    HumanGate2 --> Stage3_Impl: "Human approves LLD & Dev Plan"
    Stage3_Impl --> Stage4_InternalReview: "Thor implements features 1..N (>=95% JUnit + Bruno) & writes changelist.md"
    Stage4_InternalReview --> Stage3_Impl: "Loki or Odin raises [BLOCKER]"
    Stage4_InternalReview --> HumanGate3: "Loki LGTM + Odin LGTM -> Finalized CL package"
    HumanGate3 --> Stage3_Impl: "Human requests CL changes"
    HumanGate3 --> Stage5_Branch: "Human approves CL"
    Stage5_Branch --> HumanGate4: "Branch & atomic commits created locally"
    HumanGate4 --> [*]: "Human confirms -> git push"
```

---

## Stage-by-Stage Handoff Contracts

### Step 0: Dynamic Project Context Discovery
- **Skill**: [`project-context`](../skills/project-context/SKILL.md)
- **Contract**: Discover actual build manifests, packages, error/message catalogs, database/index configs, `>= 95%` coverage commands, API specs, and Bruno runners. Never invent non-existent packages.

### Stage 1: Staff Architecture & System Design (Odin — L6+)
- **Skills**: [`odin-staff-engineer`](../skills/odin-staff-engineer/SKILL.md), [`system-design-and-reliability`](../skills/system-design-and-reliability/SKILL.md)
- **Outputs**: `docs/design/<feature-slug>/hld.md` and `adr-NNN-<decision>.md`.
- **🛑 Human Gate 1 (Hard Stop)**: Present HLD, ADRs, One-Way Door trade-offs, and open questions. **Wait for explicit human approval. Zero LLD or code written.**

### Stage 2: Low-Level Design & Feature Decomposition (Loki — L5)
- **Skills**: [`loki-sde3-engineer`](../skills/loki-sde3-engineer/SKILL.md), [`clean-code-and-standards`](../skills/clean-code-and-standards/SKILL.md)
- **Entry**: Human Gate 1 approved.
- **Outputs**: `docs/design/<feature-slug>/lld.md` and `development-plan.md` (ordered vertical features with exact files, `>= 95%` JUnit + BVA test matrices, and complete Bruno scenarios).
- **🛑 Human Gate 2 (Hard Stop)**: Present LLD and Feature Development Plan. **Wait for explicit human approval. Zero production or test code written.**

### Stage 3: Iterative Clean Code Implementation & CL Generation (Thor — L4)
- **Skills**: [`thor-developer`](../skills/thor-developer/SKILL.md), [`clean-code-and-standards`](../skills/clean-code-and-standards/SKILL.md), [`code-review`](../skills/code-review/SKILL.md)
- **Entry**: Human Gate 2 approved.
- **Execution**: Implement `Feature 1..N` sequentially -> verify formatter, `>= 95%` JUnit/integration coverage, 3-way API spec parity, and full Bruno suite after each feature -> tick `[x]` in `development-plan.md` -> generate `docs/design/<feature-slug>/changelist.md` and submit to Loki & Odin.

### Stage 4: Dual Internal Code Review -> Human CL Review
- **Skills**: [`code-review`](../skills/code-review/SKILL.md), [`loki-sde3-engineer`](../skills/loki-sde3-engineer/SKILL.md), [`odin-staff-engineer`](../skills/odin-staff-engineer/SKILL.md)
- **Internal Pass 1 (Loki L5)**: Verifies `changelist.md` & diff against `lld.md`, Clean Code, `>= 95%` tests, and Bruno suite (`[BLOCKER]`/`[SUGGESTION]`/`[NIT]`).
- **Internal Pass 2 (Odin L6+)**: Verifies `changelist.md` & diff against `hld.md`, `adr-*.md`, 3-way parity, rollback safety, and security/CVEs.
- **Remediation**: Thor fixes every `[BLOCKER]` and re-verifies until **both Loki and Odin record `LGTM`**.
- **🛑 Human Gate 3 (Hard Stop)**: Finalize `docs/design/<feature-slug>/changelist.md` with Loki & Odin sign-offs, file map, coverage proof, and Bruno metrics. **Present the CL to the human and wait for explicit human approval** (re-enter Stage 3 if human requests changes).

### Stage 5: Branch Creation & Push Confirmation Gate
- **Skill**: [`thor-developer`](../skills/thor-developer/SKILL.md)
- **Entry**: Human Gate 3 approved.
- **Execution**: Create topic branch (`feature/<slug>`, `fix/<slug>`, etc.) and commit atomic Conventional Commits locally.
- **🛑 Human Gate 4 (Hard Stop)**: Report branch name, commits, verification metrics, and approval chain, and **wait for explicit human confirmation before running `git push`**.
