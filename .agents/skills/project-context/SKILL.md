---
name: project-context
description: >-
  Dynamic repository discovery skill making Odin, Loki, and Thor plug-and-play across any project.
  Use as Step 0 before authoring HLDs, LLDs, Development Plans, code, tests, or reviews to discover
  the host project's actual build, packages, error contracts, indexes, >= 95% coverage gates, and
  Bruno suites.
---

# Dynamic Project Context Discovery (Step 0 — Plug-and-Play)

Never guess or hardcode a repository's stack, packages, error codes, or commands. Run this 5-point inspection first so every design, implementation, and review is grounded in the live workspace.

## 5-Point Discovery Checklist
1. **Build, Toolchain & Quality Commands**: Inspect root build/CI manifests (`build.gradle*`, `pom.xml`, `package.json`, `pyproject.toml`, `go.mod`, `Dockerfile`, `.github/workflows/*`). Record exact compile, formatter/linter, static analysis, and runtime commands (e.g., locate JDK via `$JAVA_HOME` or `~/.sdkman/candidates/java/current` if not in `PATH`).
2. **Active Source Packages & Layering**: List actual source directories (`src/main/`, etc.), layering direction (`controller -> service -> mapper -> repository`), DTO/mapper patterns, and auth/security filters.
3. **Canonical Error & Message Catalog**: Locate the single centralized exception handler (`ExceptionAdvice` or equivalent), error enum (`ErrorType`), error models, and externalized message catalog (`messages/message.yml`).
4. **Persistence & Index Authority**: Identify the database, auditing base entity, ID generator conventions, and centralized index/migration files (e.g., `config/index-config.yml`).
5. **Testing (`>= 95%`), API Specs & Bruno Tooling**: Locate the unit/integration test harness (e.g., Testcontainers `BaseTestSetup`), coverage gate command (`>= 95%`), static API spec location (e.g., `api-docs/*.json` + `springdoc-config.yml`), and Bruno runner (`bruno/`, `./regression.sh`).

## Just-in-Time Packages & Skills Rule (YAGNI)
- **Zero Speculative Packages or Dependencies**: Never reference non-existent packages, pre-create empty directories/DTOs, or add unused build dependencies/exclusions. Add new packages and dependencies only when a feature actively requires them, and remove them when unused.
- **Just-in-Time Skills**: Keep `.agents/skills/` minimal (`project-context` + 1 skill per agent). Add a focused `.agents/skills/<domain>/SKILL.md` only when the project adopts a recurring specialized domain (e.g., messaging, gRPC, scheduled batch pipelines).
