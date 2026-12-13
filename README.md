# Bank Case Management

## Product

We build Bank Case Management. Bank officers track customer cases from creation to resolution.

## Core item

A **Case**: `CaseId` (UUID), `CaseNumber` (business key, e.g. `CASE-001`), status (`New`, `InProgress`, `Resolved`) and title.

## Status table

| From | To | Allowed |
|---|---|---|
| New | InProgress | Yes |
| InProgress | Resolved | Yes |
| New | Resolved | No |
| Resolved | New | No |

The same four rows are the `@CsvSource` in `CasePolicyTest`.

## Forbidden — why

- **New → Resolved**: a case must be taken into work before it is resolved. Skipping that step would close a customer's problem nobody looked at.
- **Resolved → New**: a resolved case is final. Reopening it would change a closed record in the bank's audit trail; a new problem is a new case.

The rules live in `domain`: `CasePolicy` (the table), `CaseStopRule` (resolved is final), joined by `RuleChain`.

## Structure

- `domain`: plain Java, no Spring. Ids, statuses, policy, rules, domain errors.
- `app`: Spring Boot. Packages `config`, `handler`, `persistence`, `client`, `dto`.

```
  dto            client             handler              config
  CreateCase     HttpCaseNotifier   CaseController       Application
  CaseResponse   DownstreamConfig   AuthController       CaseService (@Service)
                                    ApiErrors            SecurityConfig, RuleConfig
       \               \                /                     |
        \               \              /               injects Rule
         \               \            /                       |
                          domain  (Maven module, no Spring)
              CaseId  CaseNumber  CaseStatus  CasePolicy
              Rule  ←  TransitionRule, CaseStopRule  (RuleChain)
              CaseNotifier (port), domain errors
```

Arrows point inward: `app` packages depend on `domain`, never the other way. `persistence` (JPA entity, `CaseJpa`, `CaseMapper`) sits beside them on the outside ring.

`domain` has no Spring dependency, so a Spring import there does not compile. `DomainHasNoSpringTest` also checks for JDBC, JPA and validation imports.

## Architecture

Bank Case Management is **one modular monolith**: one Spring Boot program, one PostgreSQL database, one deploy.

**Modules**

| Module | What it owns |
|---|---|
| `domain` (Maven module) | case ids, statuses, `CasePolicy`, rules, the `CaseNotifier` port, domain errors. Plain Java, compiles without `spring-web` |
| `app` → `handler` | HTTP: REST controllers, login, `ApiErrors`, `CorrelationFilter` |
| `app` → `config` | `CaseService` (transactions), security, beans |
| `app` → `persistence` | JPA entity and repository for `bank_case`; Flyway owns the schema |
| `app` → `client` | `HttpCaseNotifier`, the only outbound HTTP call |
| `app` → `static` | the auth page served at `/` by the same process |

**External systems**

| System | How we talk to it |
|---|---|
| PostgreSQL | JDBC through JPA; schema from Flyway `V1` |
| Notification service | one `POST /notifications` after commit, `app.downstream.base-url`, timeout `2s`. Side effect: a timeout does not undo the status |
| Browser | the auth page on `/`, JWT in a JavaScript variable only |

**What could become a service later:** notifications. They already sit behind the `CaseNotifier` port and run after commit, so moving them out changes only the adapter in `client`, not `domain` or `CaseService`.

**What we did not split, and why:** case status and its storage stay together. A status change and its row must commit in one transaction; across two services that becomes a distributed transaction, a second deploy and a network failure in the middle of every change. One team and one database do not need that.

## Run

```bash
mvn -q verify                  # all tests
mvn -q install -DskipTests     # once, so app sees domain
mvn -pl app spring-boot:run    # start on http://localhost:8080
```

PostgreSQL must run on `localhost:5432`, database `css`, user `css` / `css`.

## Database

- Table `bank_case`: `id` (PK), `business_key` (UNIQUE NOT NULL), `status` (CHECK New, InProgress, Resolved), `title`, `created_at`.
- Flyway creates it from `db/migration/V1__create_bank_case.sql`. Hibernate only validates.
- Access through JPA: `CaseEntity`, `CaseJpa` (`persist`, `find`, `flush`), `CaseMapper`.
- `insertTwice` in one transaction leaves 0 rows. A second `register` with the same key leaves 1 row.
- Isolation is `READ_COMMITTED`. Duplicates are stopped by `UNIQUE`, not by isolation.

Reset the local database (as `postgres`):

```sql
DROP DATABASE IF EXISTS css WITH (FORCE);
CREATE DATABASE css OWNER css;
```

## API

- `POST /api/v1/bank-cases` with `businessKey` and `title` (max 120): 201 and `Location`.
- `GET /api/v1/bank-cases/{id}` by UUID: 200.
- `POST /api/v1/bank-cases/{id}/take`: New to InProgress.
- `POST /api/v1/bank-cases/{id}/resolve`: InProgress to Resolved (locked, see Security).
- `GET /api/me`: the user and roles from the token.

Errors are `{"code","message","correlationId"}`, no stack trace:

- 400 `VALIDATION`: blank field, title over 120, body not JSON, id not a UUID
- 401 `UNAUTHENTICATED`, 403 `FORBIDDEN`
- 404 `NOT_FOUND`, 409 `DUPLICATE` or `TRANSITION_NOT_ALLOWED`
- 415 `UNSUPPORTED`, 500 `INTERNAL`

`X-Correlation-Id` is chosen once by `CorrelationFilter` (see Observability).

Swagger: `/swagger-ui.html`, spec at `/v3/api-docs`. Use **Authorize** with a token from login.

## Configuration

- `application.yaml`: shared settings, default profile `dev`, no secrets.
- `application-dev.yaml`: local database, downstream `http://localhost:9090` with `2s` timeout, dev JWT secret.
- `application-prod.yaml`: everything from env vars (`CSS_DB_URL`, `CSS_DB_USER`, `CSS_DB_PASSWORD`, `APP_DOWNSTREAM_BASEURL`, `CSS_JWT_SECRET`, `CSS_OFFICER_PASSWORD_HASH`, `CSS_SUPERVISOR_PASSWORD_HASH`). A missing one stops the boot.

Actuator exposes only `health` and `info`. `env`, `metrics`, `beans` and `heapdump` are 404.

`server.port` is `${PORT:8080}`; locally it stays 8080.

## Security

Login once, then send `Authorization: Bearer <token>`. No token or a bad token gives 401. A wrong role gives 403.

Roles: **OFFICER** (junior) and **SUPERVISOR** (senior). Locked action: **resolve**.

| Action | OFFICER | SUPERVISOR | No token |
|---|---|---|---|
| Login | yes | yes | allowed |
| Create, read, take a case | yes | yes | 401 |
| **Resolve** a case | **403** | yes | 401 |
| `GET /api/me` | yes | yes | 401 |
| Health, info, page, Swagger | yes | yes | allowed |
| Anything else | 403 | 403 | 401 |

Users (the same two names in `dev` and `prod`):

- `nargiz`: OFFICER
- `asiya`: SUPERVISOR

Only BCrypt hashes are stored, in `application-dev.yaml` under `app.dev-users`. The plain passwords are not in the repository; they are given to the reviewer privately. To change one, put a new `{bcrypt}` hash in that file. In `prod` the hashes come only from the env vars `CSS_OFFICER_PASSWORD_HASH` and `CSS_SUPERVISOR_PASSWORD_HASH` on the host, never from git.

Login: `POST /api/v1/auth/login` returns `accessToken`, `tokenType: Bearer`, `expiresIn: 900`.

- Token: HS256, issuer `bank-case-management`, `roles` without `ROLE_`, 15 minutes.
- Wrong user or password: 401 `bad username or password`.
- Missing or invalid token: 401 `valid token required`.
- Wrong role: 403 `not allowed for your role`.

Resolve takes the actor from `Authentication.getName()`, never from JSON. OFFICER is stopped by the URL rule and by `@PreAuthorize`, so the service is never called.

`take` exists because a new case cannot go straight to Resolved.

Secret `app.jwt.secret`: in dev yaml, `${CSS_JWT_SECRET}` in prod, at least 32 characters, not in Java code.

Filter chain order: login, health, other actuator paths (404, not exposed), page, Swagger, resolve (SUPERVISOR), `/api/v1/**` (both roles), `/api/me`, then `denyAll`. CSRF off, stateless, no form login, no Basic.

## Downstream

Every status change (`take`, `resolve`) calls `POST {app.downstream.base-url}/notifications` with `caseId` and `status`, **after** the row is committed. It is a side effect, not a required check.

| | Notification after commit |
|---|---|
| When | After `InProgress` / `Resolved` is committed |
| Timeout or 5xx | **A timeout completes the action.** The case stays `Resolved`, the client gets **200**. |
| What is logged | `correlationId` and `notification failed` |
| Second time | A second resolve of a resolved case returns it and does not call the notifier again |

- Timeout, 429 and 5xx map to `DownstreamUnavailable`; other 4xx map to `DownstreamRejected`. Both live in `domain`, both are caught in `CaseService`.
- 503 and 422 do not apply to this operation: resolve keeps its 200.
- The POST is sent once, never retried. No read to retry.
- Client: `RestClient` built from `DownstreamProperties`; connect and read timeout are `app.downstream.timeout` (`2s`).

## Observability

Two signals: **logs** and **metrics**.

- `CorrelationFilter` runs before Spring Security. It takes `X-Correlation-Id` if it is 1–64 characters with no spaces, otherwise it creates one UUID. The same id goes into the response header, the MDC, every error body (400, 401, 403, 404, 409, 500), the outgoing POST and the log line `correlationId=<id>`.
- Logs carry ids only: no case title, IIN, password or token.
- Metrics stay in-process (the `RestClient.Builder` is the one Boot observes). `/actuator/metrics` is 404.

## Docker

```powershell
docker build -t bank-case-management:local .
docker run --rm -p 8080:8080 `
  -e SPRING_PROFILES_ACTIVE=prod `
  -e CSS_DB_URL=jdbc:postgresql://host.docker.internal:5432/css `
  -e CSS_DB_USER=css `
  -e CSS_DB_PASSWORD=css `
  -e CSS_JWT_SECRET=<32+ characters> `
  -e APP_DOWNSTREAM_BASEURL=http://host.docker.internal:9090 `
  -e CSS_OFFICER_PASSWORD_HASH=<{bcrypt} hash> `
  -e CSS_SUPERVISOR_PASSWORD_HASH=<{bcrypt} hash> `
  bank-case-management:local
```

PostgreSQL runs on the host; inside the container `localhost` is the container itself, so the URL uses `host.docker.internal`. Flyway applies `V1` on start. The image is JRE + one jar, runs as user `app`, has no secrets.

- `GET http://localhost:8080/actuator/health` → 200 `{"status":"UP"}`
- `GET http://localhost:8080/actuator/env` → 404

The image is not pushed to a registry; Render builds the same `Dockerfile` (see Deploy).

## CI

`.github/workflows/ci.yml` runs `mvn -B -ntp verify` against Postgres 16 and Temurin 21 on every push and pull request. A second job, `deploy`, runs only on a push to `main` after `verify` is green and POSTs the Render deploy hook from the GitHub secret `RENDER_DEPLOY_HOOK`. A pull request stops at `verify`; a red `main` does not deploy.

Green run: https://github.com/assiyaaas/bank-case/actions/runs/47501843548 (commit `b9f42b8`). Earlier green run for the Lab 6 commit `aca65ad`: https://github.com/assiyaaas/bank-case/actions/runs/47497508239

## Deploy

One Docker web service and one PostgreSQL database on Render. Profile `prod`. Auto-deploy on Render is **off**; the `deploy` job in `ci.yml` is the only deploy.

- API and page: https://bank-case-management.onrender.com
- Health: https://bank-case-management.onrender.com/actuator/health → 200 `{"status":"UP"}`; `/actuator/env` and `/actuator/heapdump` → 404
- Database `bank-case-db` (PostgreSQL 16, Oregon) created 2026-12-12; the free plan deletes it on 2027-01-11
- First CD run: https://github.com/assiyaaas/bank-case/actions/runs/48871389541 (verify, then deploy)

Env vars on the Render service (values only in the dashboard, names only in git):

| Name | Value |
|---|---|
| `SPRING_PROFILES_ACTIVE` | `prod` |
| `CSS_DB_URL` | `jdbc:postgresql://<internal host>:5432/<database>`, no password in the URL |
| `CSS_DB_USER`, `CSS_DB_PASSWORD` | from the Render database page, not `css` / `css` |
| `CSS_JWT_SECRET` | 32+ random characters |
| `APP_DOWNSTREAM_BASEURL` | `https://example.com`, a stand-in so boot can bind the URL |
| `CSS_OFFICER_PASSWORD_HASH`, `CSS_SUPERVISOR_PASSWORD_HASH` | `{bcrypt}` hashes for `nargiz` and `asiya` |

`PORT` is set by Render. The free service sleeps after 15 minutes; open the URL a minute before the demo.

## Auth page

Open http://localhost:8080/ and sign in as `nargiz`. Open a case, take it, try Resolve (403, status unchanged). Log out, sign in as `asiya`, Resolve (200, Resolved). Log out and call the API (401).

The token is kept only in a JavaScript variable.

## Tests

- `CasePolicyTest`: status table, ids, numbers.
- `CaseServiceNotifierTest`: Mockito, notify once, never on a forbidden move.
- `CaseJpaSliceTest`: JPA only, `UNIQUE` and `CHECK`.
- `CaseDatabaseTest`: counts 0 and 1.
- `CaseControllerWebTest`: web slice with security and `CorrelationFilter`. 401, 403, senior resolve, `/api/me`, Lab 4 codes with a token, one correlation id in header and body.
- `HttpCaseNotifierTest`: real socket, no Spring. 1 s sleep vs 200 ms client gives `DownstreamUnavailable`; 503 / 429 / 400 posted once; outgoing header carries the id.
- `CaseServiceDownstreamTest`: timeout, 503 and 400 still resolve; a second resolve does not notify.
- `TokenServiceTest`: issue a token and decode it.
- `ApiIntegrationTest`: real login on PostgreSQL, full flow.
- `DownstreamPropertiesTest`, `CaseServiceTest`, `DomainHasNoSpringTest`.
