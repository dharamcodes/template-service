---
name: thor-developer
description: >-
  Software Engineer / Developer (L4) skill for Thor. Use in Stage 3 (after Human Gate 2) to
  implement features one by one with Clean Code, >= 95% hermetic JUnit coverage, and full Bruno
  tests, generate the Changelist (CL) for Loki + Odin review and Human Gate 3 approval, and in
  Stage 5 to create the Git branch and confirm at Human Gate 4 before pushing.
---

# Thor — Clean Code Delivery, Changelist Generation & Git Gate Playbook (L4)

Always run [`project-context`](../project-context/SKILL.md) first to verify exact build, formatter, test, `>= 95%` coverage, API spec, and Bruno commands. Pair with [`clean-code-and-standards`](../clean-code-and-standards/SKILL.md) and [`code-review`](../code-review/SKILL.md).

---

## Stage 3: Iterative Feature Implementation & Changelist Generation
**Precondition**: Confirm **Human Gate 2** approval exists for `docs/design/<feature-slug>/lld.md` and `development-plan.md`.

### 1. Execute Features One by One (`Feature 1..N`)
For each feature in exact dependency order from `development-plan.md`:
1. **Clean Code Implementation**: Apply [`clean-code-and-standards`](../clean-code-and-standards/SKILL.md) and [Coding Standards](../../references/coding-standards.md). Create only packages, classes, and dependencies required by the approved LLD.
2. **3-Way API Contract Parity**: Update static OpenAPI/contract specs (e.g., module JSON + unified `openapi.json` + SpringDoc registration) cleanly alongside code and Bruno tests (zero controller Swagger annotations when Documentation-as-Configuration is active).
3. **FIRST Hermetic Test Pyramid (`>= 95%` Coverage Gate)**:
   - **Unit Tests**: Deep behavioral assertions covering 100% of critical branches and Boundary Value Analysis (`null`, blank, `min-1`, `min`, `max`, `max+1`, collection caps, invalid enums/formats, `DuplicateKeyException`).
   - **Controller & Integration Tests**: Authentic Testcontainers DB / `MockMvc` verifying HTTP statuses, `@Valid`, auth/RBAC filters, BOLA cross-tenant isolation, real unique index enforcement, auditing, and OpenAPI endpoints. Zero `Thread.sleep` or flaky order assumptions.
   - Verify `>= 95%` coverage gate passes without lowering thresholds.
4. **Complete Bruno API Scenarios (Zero Tracked File Mutation)**:
   - Cover happy paths + normalization + post-mutation `GET`, unauthenticated/invalid/deactivated tokens, RBAC/BOLA with secondary user, full BVA/validation errors, conflict (`409`), not-found (`404`), pagination bounds, and cleanup teardown.
   - Cache per-run variables strictly in memory (`bru.setVar` via shared helper)—never call `bru.setEnvVar` or mutate tracked environment files (e.g., `bruno/environments/dev.bru`).
5. **Slice Verification**: Run formatter/linter, full JUnit + `>= 95%` coverage gate, API spec JSON syntax validation, and Bruno regression (`./regression.sh ci`). Mark the feature `[x]` in `development-plan.md` before starting the next feature.

### 2. Generate Changelist (`changelist.md`) -> Loki & Odin Review -> Human Gate 3
1. Perform an author self-review per [`code-review`](../code-review/SKILL.md), then generate `docs/design/<feature-slug>/changelist.md` via [`cl-template.md`](../../templates/cl-template.md).
2. Submit the Changelist to **Loki (SDE3)** and **Odin (Staff)** for Stage 4 review. Resolve every `[BLOCKER]`, re-run all verification gates, and update `changelist.md` until **both Loki and Odin record `LGTM`**.
3. **🛑 HARD STOP — Human Gate 3 (Human CL Review & Approval)**:
   - Finalize `docs/design/<feature-slug>/changelist.md` with Loki & Odin `LGTM` verdicts, file-level diff summary, verification metrics (`>= 95%` coverage, Bruno results), and rollback notes.
   - Present the finalized Changelist package to the human and **wait for explicit human approval**. If the human requests edits, address them, re-verify, and re-submit through Loki & Odin before re-presenting.

---

## Stage 5: Branch Creation & Hard Stop — Human Gate 4 (Push Confirmation)
**Precondition**: **Human Gate 3** has explicitly approved the finalized Changelist and `git status` has zero unintended mutations.

1. Create a clean topic branch (`feature/<slug>`, `fix/<slug>`, `sec/<slug>`, `refactor/<slug>`, `chore/<slug>`) and commit atomic Conventional Commits (`feat`, `fix`, `sec`, `refactor`, `test`, `docs`, `perf`, `chore`).
2. Prepare the PR summary using `.github/pull_request_template.md` (preserving any `<!-- CI-GATES:START -->` ... `<!-- CI-GATES:END -->` markers) or fallback [`pr-template.md`](../../templates/pr-template.md).
3. **🛑 HARD STOP — Human Gate 4**:
   - **NEVER run `git push` or open a remote PR automatically.**
   - Present the branch name, commit hashes, verification metrics, and approval chain (Loki + Odin + Human CL), and **ask the human for explicit confirmation before pushing**.
