# Bank Case Management

A service for tracking bank customer cases from creation to resolution.

The core item is a **Case**: `CaseId` (UUID), `CaseNumber` (business key, e.g. `CASE-001`), status and title.

## Status table

| From | To | Allowed |
|---|---|---|
| New | InProgress | Yes |
| InProgress | Resolved | Yes |
| New | Resolved | No |
| Resolved | New | No |

- New to Resolved is forbidden: a case must be processed before it is resolved.
- Resolved to anything is forbidden: a resolved case cannot change.

The rules live in `domain`: `CasePolicy` (the table), `CaseStopRule` (resolved is final), joined by `RuleChain`.

## Structure

- `domain`: plain Java, no Spring. Ids, statuses, policy, rules, domain errors.
- `app`: Spring Boot. Packages `config`, `handler`, `persistence`, `client`, `dto`.

`domain` has no Spring dependency, so a Spring import there does not compile. `DomainHasNoSpringTest` also checks for JDBC, JPA and validation imports.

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

`X-Correlation-Id` is echoed, or a new one is created.

Swagger: `/swagger-ui.html`, spec at `/v3/api-docs`. Use **Authorize** with a token from login.

## Configuration

- `application.yaml`: shared settings, default profile `dev`, no secrets.
- `application-dev.yaml`: local database, downstream `http://localhost:9090` with `2s` timeout, dev JWT secret.
- `application-prod.yaml`: everything from env vars (`CSS_DB_URL`, `CSS_DB_USER`, `CSS_DB_PASSWORD`, `CSS_DOWNSTREAM_URL`, `CSS_JWT_SECRET`).

Actuator exposes only `health` and `info`.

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

Dev users (profile `dev` only):

- `nargiz`: OFFICER
- `asiya`: SUPERVISOR

Only BCrypt hashes are stored, in `application-dev.yaml` under `app.dev-users`. The plain passwords are not in the repository; they are given to the reviewer privately. To change one, put a new `{bcrypt}` hash in that file. Prod has no users.

Login: `POST /api/v1/auth/login` returns `accessToken`, `tokenType: Bearer`, `expiresIn: 900`.

- Token: HS256, issuer `bank-case-management`, `roles` without `ROLE_`, 15 minutes.
- Wrong user or password: 401 `bad username or password`.
- Missing or invalid token: 401 `valid token required`.
- Wrong role: 403 `not allowed for your role`.

Resolve takes the actor from `Authentication.getName()`, never from JSON. OFFICER is stopped by the URL rule and by `@PreAuthorize`, so the service is never called.

`take` exists because a new case cannot go straight to Resolved.

Secret `app.jwt.secret`: in dev yaml, `${CSS_JWT_SECRET}` in prod, at least 32 characters, not in Java code.

Filter chain order: login, health, page, Swagger, resolve (SUPERVISOR), `/api/v1/**` (both roles), `/api/me`, then `denyAll`. CSRF off, stateless, no form login, no Basic.

## Auth page

Open http://localhost:8080/ and sign in as `nargiz`. Open a case, take it, try Resolve (403, status unchanged). Log out, sign in as `asiya`, Resolve (200, Resolved). Log out and call the API (401).

The token is kept only in a JavaScript variable.

## Tests

- `CasePolicyTest`: status table, ids, numbers.
- `CaseServiceNotifierTest`: Mockito, notify once, never on a forbidden move.
- `CaseJpaSliceTest`: JPA only, `UNIQUE` and `CHECK`.
- `CaseDatabaseTest`: counts 0 and 1.
- `CaseControllerWebTest`: web slice with security. 401, 403, senior resolve, `/api/me`, and Lab 4 codes with a token.
- `TokenServiceTest`: issue a token and decode it.
- `ApiIntegrationTest`: real login on PostgreSQL, full flow.
- `DownstreamPropertiesTest`, `CaseServiceTest`, `DomainHasNoSpringTest`.
