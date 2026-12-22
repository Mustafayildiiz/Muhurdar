---
title: "AGENTS.md (ajan kuralları)"
tags:
  - proje/muhurdar
  - tur/prompt
created: 2026-12-22
updated: 2026-12-22
---

⬆️ [[Mühürdar]]

# AGENTS.md (ajan kuralları)

Bu notun "Dosya içeriği" bölümü, repo kökündeki `AGENTS.md` dosyasının birebir içeriğidir. Repodaki `CLAUDE.md` yalnızca şu satırı içerir, böylece Claude Code her oturumda `AGENTS.md`'yi okur:

```text
@AGENTS.md
```

## Dosya içeriği
```markdown
# Muhurdar – Agent Rules

You are working on Muhurdar, a change and access management web app with an AI test agent.
Read this file fully before every task.

## Sources of truth
- Requirements and design live in `docs/` (a copy of the owner's Obsidian vault; notes are in Turkish).
- Start with the documents your issue lists. Always respect:
  - `docs/02-functional-requirements.md` – states, approval chains, invariants R1–R11
  - `docs/11-api-contract.md` – request/response shapes
  - `docs/12-error-codes.md` – the only allowed error codes
  - `docs/13-audit-events.md` – the only allowed audit actions
  - `docs/14-seed-data.md` – users, systems, permissions
  - `docs/15-development-workflow.md` – git, PR and done rules
  - `docs/16-issues.md` – the full issue backlog (same text as the GitHub issues)
- UI: Figma file linked in `docs/05-ui-ux-guidelines.md`. If Figma and docs disagree, docs win.
- `docs/prompts/` are early phase summaries. Issues and the numbered docs win if they differ.
- Never edit `docs/` yourself. If code and docs conflict, or docs are missing something,
  stop and ask, or note it in the PR description and the issue. Do not guess.

## Stack
Java 25, Spring Boot 4, Spring Security, Spring Data JPA, Thymeleaf + Bootstrap 5,
PostgreSQL 17, Flyway, Maven, MapStruct, JUnit 5, Mockito, Testcontainers, Selenium, JaCoCo.
No Lombok. DTOs are Java records.

## Architecture rules
- Maven modules: root aggregator `pom.xml`; `app` (Spring Boot), `llm` (LlmClient + Gemini), `e2e`, `agent`.
  `agent` must not depend on `app`.
- Packages under `com.muhurdar` (in `app`): core, model, repository, service, mapper, web, api, job, dto.
- All business rules live in `service`. Controllers (web and api) only map and delegate.
- Web and REST use the same services.
- Get time only from the injected `Clock`. Time zone Europe/Istanbul.
- No Turkish characters in Java identifiers.
- No hardcoded UI text: every string goes to `messages_tr.properties` and `messages_en.properties`.
- Every interactive element has a `data-testid` matching the Figma layer name.
- Colors only from theme variables; light and dark theme (`data-bs-theme`) must both work.
- API errors are ProblemDetail with a `code` from `ErrorCode`; never invent codes outside the catalog.
- Every state or permission change writes an audit event in the same transaction.
- Optimistic locking (`@Version`) on changes and approval steps.
- Schema changes only via new Flyway migrations; never modify an existing migration.
- Secrets only from environment variables; never commit keys or passwords
  (the dev/test seed password in profile config is the only exception).

## Tests
- Unit `*Test`, integration `*IT` (Testcontainers), E2E `*E2E` in `e2e/` (runs only with `-Pe2e`).
- Commands: `mvn test` (unit), `mvn -pl app verify -DskipUnitTests` (IT), `mvn -pl e2e verify -Pe2e` (E2E, app running).
- Every invariant test carries `@Tag("R1")` … `@Tag("R11")`; each R rule needs a positive and a negative test.
- Selenium locates elements only by `data-testid`.
- Service package coverage must stay ≥ 80 % lines and branches (JaCoCo).
- Run `mvn spotless:apply` and `mvn verify` before opening a PR; report the result.

## Git
- Branch: `<type>/<issue>-<short-name>`, e.g. `feat/12-approval-chain`.
- Conventional Commits, English, imperative, ≤ 72 chars.
- PR: title like the commit, body contains `Closes #<issue>`, what changed, test results, doc conflicts.
- Never push to `main`. Never merge your own PR: the coordinator session reviews and squash-merges it
  when CI is green and every acceptance criterion is met. Fix review comments on the same branch.
- Commits use the repository owner's git identity. Never add Claude or any AI tool as author,
  co-author or contributor: no `Co-Authored-By` lines, no "Generated with" lines, not in README,
  pom.xml or any other file.

## Scope
- Change only files your issue needs. No drive-by refactors.
- If the issue is unclear or blocked by another issue, stop and ask.
```
