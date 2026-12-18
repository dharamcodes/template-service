# Modular Multi-Agent Engineering Framework (`.agents/`)

A portable, plug-and-play engineering framework built on **principal-level engineering standards** across **Odin (Staff L6+)**, **Loki (SDE3 L5)**, and **Thor (Developer L4)**, with **Human-in-the-Loop (HITL)** review gates at every stage.

Drop `AGENTS.md` and `.agents/` into **any repository**—agents dynamically discover the project's stack, packages, error contracts, indexes, `>= 95%` coverage gates, API specs, and Bruno regression suites via [`project-context`](./skills/project-context/SKILL.md).

---

## Folder Structure

```text
.agents/
├── README.md                                       # Framework overview & directory guide
├── agents/                                         # Modular subagent personas (tools, skills, hard gates)
│   ├── odin.md                                     # Staff Engineer (L6+): HLD, ADRs, Staff Review
│   ├── loki.md                                     # SDE3 (L5): LLD, Dev Plan, SDE3 Review
│   └── thor.md                                     # Developer (L4): Clean Code, >=95% JUnit, Bruno, CL & Git
├── skills/                                         # Core role playbooks + shared engineering craft skills
│   ├── project-context/SKILL.md                    # Step 0: Dynamic stack, package & quality gate discovery
│   ├── odin-staff-engineer/SKILL.md                # Odin Stage 1 (HLD/ADR + Gate 1) & Stage 4 (Staff Review)
│   ├── loki-sde3-engineer/SKILL.md                 # Loki Stage 2 (LLD/Dev Plan + Gate 2) & Stage 4 (SDE3 Review)
│   ├── thor-developer/SKILL.md                     # Thor Stage 3 (Feature Impl + CL) & Stage 5 (Branch + Push Gate)
│   ├── clean-code-and-standards/SKILL.md           # Clean Code, SOLID, Coding Standards, Security & Perf
│   ├── code-review/SKILL.md                        # Code Review Standard & Human CL Package Protocol
│   └── system-design-and-reliability/SKILL.md      # System Design Docs, SRE SLOs, STRIDE Threat Model, FMEA & PRR
├── templates/                                      # Standardized artifacts saved to docs/design/<feature-slug>/
│   ├── hld-template.md                             # Stage 1: High-Level Design (System Design Doc)
│   ├── adr-template.md                             # Stage 1: Architecture Decision Record (One-Way/Two-Way Doors)
│   ├── lld-template.md                             # Stage 2: Implementation-Ready LLD + ESR Indexes + Flows
│   ├── dev-plan-template.md                        # Stage 2: Ordered Vertical Feature Breakdown & Test Plan
│   ├── cl-template.md                              # Stage 3/4: Changelist Package (Loki+Odin -> Human Gate 3)
│   └── pr-template.md                              # Stage 5: Pull Request description template
└── references/                                     # On-demand deep engineering manuals
    ├── delivery-lifecycle.md                       # End-to-end 5-Stage Lifecycle & 4 Human-in-the-Loop Gates
    ├── coding-standards.md                         # Clean Code & Coding Standards Reference Manual
    └── code-review-guide.md                        # Code Review Guide & Severity Rubric Manual
```

---

## 5-Stage Lifecycle & 4 Human-in-the-Loop Gates

| Stage | Owner | Deliverables (`docs/design/<slug>/`) | Mandatory Human-in-the-Loop Gate |
| :-: | :--- | :--- | :--- |
| **1** | **Odin** (Staff L6+) | `hld.md`, `adr-*.md`, Mermaid architecture & threat model | **Human Gate 1**: Human reviews & approves HLD + ADRs (zero code written) |
| **2** | **Loki** (SDE3 L5) | `lld.md`, feature-sliced `development-plan.md` | **Human Gate 2**: Human reviews & approves LLD + Dev Plan (zero code written) |
| **3** | **Thor** (Dev L4) | Feature-by-feature Clean Code, `>= 95%` JUnit, full Bruno suite, `changelist.md` | Submits `changelist.md` to Loki & Odin |
| **4** | **Loki** + **Odin** -> **Human** | Internal dual code review -> finalized `changelist.md` | **Human Gate 3**: After Loki & Odin `LGTM`, human reviews & approves final CL |
| **5** | **Thor** / Coordinator | Feature branch + atomic Conventional Commits + PR draft | **Human Gate 4**: Human explicitly confirms before `git push` |
