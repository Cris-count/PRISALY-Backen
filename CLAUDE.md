# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

PRISALY backend: a modular monolith (Maven modules `m1`–`m7` + `app`) on Spring Boot 4.1.2 / Java 21, with PostgreSQL 16.15 and Flyway. Code, comments, docs and commit messages are mostly in Spanish; follow that.

## Commands

Windows: `.\mvnw.cmd`; Unix/CI: `./mvnw`. Always pass `-pl <module>` from the repo root.

```powershell
copy .env.example .env            # then set POSTGRES_PASSWORD / DATABASE_PASSWORD (never commit .env)
docker compose up -d              # Postgres 16.15, volume prisaly_pg_data
.\mvnw.cmd -B -pl app -am package -DskipTests       # build the boot jar (app/target/app-0.0.1-SNAPSHOT.jar)

.\mvnw.cmd -B -pl m1 test                           # unit tests of one module
.\mvnw.cmd -B -pl m5 test -Dtest=NombreDeLaClaseTest    # single unit test (add #metodo for one method)
.\mvnw.cmd -B -pl app -am -Pdocker-it verify        # unit + integration tests (needs Docker)
.\mvnw.cmd -B -pl m5 -am -Pdocker-it verify -Dit.test=NombreIT -Dtest=none -Dsurefire.failIfNoSpecifiedTests=false   # single IT
```

- Surefire (`test`) excludes `*IT.java`, `*ITCase.java` and `PostgreSqlDockerSmokeTest`; those run only under the `-Pdocker-it` profile via Failsafe, using Testcontainers Postgres 16.15 with the canonical Flyway migrations.
- JaCoCo writes a merged unit+IT report per module to `target/site/jacoco-unido` (no thresholds).
- `spring-boot:run` on the reactor parent fails (no main class). Run the jar instead. On Windows/Docker Desktop, host JDBC to `localhost:5432` can fail with `Connection reset`; the README's recommended recipe runs the jar in `eclipse-temurin:21-jre` on the `prisaly-backend_default` network with `DATABASE_URL=jdbc:postgresql://postgres:5432/prisaly?sslmode=disable`.
- Never use `docker compose down -v`: it deletes the `prisaly_pg_data` volume.
- CI (`.github/workflows/backend-ci.yml`) runs on PRs to `develop`: it pins Maven 3.9.11 and runs the full reactor with `docker-it` via `.github/scripts/integration_validation.py`, and fails if expected test suites are missing.

## Architecture

**Modules and dependencies.** `app` depends on all modules and holds the boot class, security, HTTP wiring, Flyway migrations and cross-module adapters. Domain modules:

| Module | Domain | Depends on |
|---|---|---|
| m1 | identity, users, roles, permissions, personnel and student auth | — |
| m2 | academic management (placeholder, no logic) | — |
| m3 | academic cases (Case Builder, narrative, visual catalog) | — |
| m4 | sessions and convocations | m1, m3 |
| m5 | participation, attempts, answers, investigation | m1, m3, m4, m6 |
| m6 | evaluation and feedback | — |
| m7 | notices and email (no REST of its own; exercised through M4) | m1, m4 |

**Layers inside each module** (`com.prisaly.mN.{api,application,domain,infrastructure,presentation}`), hexagonal style with `application.port` interfaces implemented in `infrastructure`. `app/src/test/java/com/prisaly/config/ArquitecturaCapasTest.java` enforces it as a plain unit test (scans source imports):
- `application`, `domain` and `presentation` must not import `infrastructure`.
- `domain` must not depend on frameworks or on `application`.
- `presentation` must not receive repositories or touch persistence.
- A module may import another module **only** from its `.api.`, `.application.port.` or `.application.integration.` packages (plus a small documented exception list in that test).

When one module needs another module's behaviour and the dependency would break these rules, the bridge lives in `app` (`com.prisaly.config`, `config.m6`, `config.dc92`): adapters that implement one module's port with another module's contract. Some HTTP endpoints that span modules also live in `app` (`com.prisaly.web.*`).

**Feature flags.** Most functionality is gated in `app/src/main/resources/application.yml` under `prisaly.mN.*.enabled`, almost all `false` by default. The beans and `@Configuration` classes use `@ConditionalOnProperty`: when OFF there is no bean and no route (404). Each flag's comment cites the decision ID (DC-…, DD-…, RF-…) and whether it is authorized; some combinations deliberately fail startup (e.g. enabling M5 phase HTTP routes without `fases.enabled`). Do not switch flags on, or change their defaults, unless asked: many are candidates not yet approved by "Dirección Central".

**Database.**
- Canonical schema (BD-005.2): `app/src/main/resources/db/migration/` (V001–V009, V013). JPA runs with `ddl-auto: validate` and `hibernate.globally_quoted_identifiers=true`, so SQL uses quoted identifiers and every entity must match the migrations exactly.
- Candidate schemas live in `app/src/main/resources/db/*-propuesta/` (V011, V012, V014–V024). They are **not** on the Flyway classpath. Flags that depend on them say which one they need; ITs load them explicitly. Pick the next free version number across both locations.
- Provisioning SQL (roles/catalog seeds) is in `docs/provision/`.

**HTTP and security.** Context path `/api`; routes are `/v1/...`. `com.prisaly.config.HttpApiConfig` defines a stateless filter chain with CORS from `CORS_ORIGINS`. Public routes are listed explicitly (health, `/v1/personal/autenticar`, student access-code routes, activation); `/v1/estudiantes/**` uses the student session, everything else requires a personnel bearer token. Personnel tokens are provisional opaque in-memory tokens (`m1/docs/TD-M1-AUTH-PROVISIONAL.md`).

**Gotcha.** `.gitattributes` marks `m3/src/main/resources/prisaly/catalogo-visual/*.json` as `-text`: its SHA-256 is computed over the exact bytes, so do not reformat these files or change their line endings.

## Docs and API collections

- `docs/mapa/MAPA-BACKEN.md` (and `MAPA-DATOS.md`, `MAPA-DOCS.md`): generated index of modules, every endpoint with its controller:line and gating flag, and tables. Check the SHA at its top against `git rev-parse --short HEAD`; regenerate with `node scripts/generar-mapa.mjs backend` (the script header says `.claude/mapa/generar-mapa.mjs`, its expected location from the parent `Prisaly` folder).
- `docs/integration/` holds the integration control, the V27 traceability matrix and closure records. Feature-specific design and evidence notes are in `docs/M*-*.md`.
- Manual API testing: `bruno/` (environment `local.secrets`, gitignored) and `postman/` (mirror of the Bruno flow; `build_*.mjs` regenerate collections). The project treats Bruno/Postman runs against the booted jar, not Maven tests, as delivery evidence.

## Git

Main integration branch is `develop` (PRs target it). Do not force-push `main`/`develop`; merge only through reviewed PRs.
