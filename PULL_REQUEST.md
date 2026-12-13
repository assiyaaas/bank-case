Title: CSS-4 CSS-5 CSS-6 CSS-7 CSS-8 REST, JPA and Flyway, modules, security, downstream, Docker and CI

## Jira stories for older commits
The Jira board was set up after these commits, so their titles say `CSS-??` or have no ID. History is not rewritten; this is the mapping.

| Commit | Title | Story |
|---|---|---|
| `6827a45` | Complete Lab 1: Bank Case Management | CSS-1 |
| `10cfb6e` | Add README | CSS-1 |
| `cfede05` | Add Spring Boot integration | CSS-2 |
| `22aecab` | Update README for Spring Boot integration | CSS-2 |
| `c945042` | fix stop rule order, add package placeholders and tests | CSS-2 |
| `38e1a61` | mocked notifier port, CaseId as UUID | CSS-3 |
| `9ae2cd1` | JPA and Flyway | CSS-5 |
| `87dad72` | split into domain and app Maven modules, add JPA slice test | CSS-6 |
| `39926dc` | REST contract, profiles and actuator (Lab 4) | CSS-4 |
| `c7f6f13` | test: title of 120 characters is created | CSS-4 |
| `8ae9688` | CSS-7 Spring Security, JWT and the auth page (Lab 5) | CSS-7 |
| `4c06410` | Complete Lab 6 integration and Docker CI | CSS-8 |
| `09d5e44` | Remove unused CSS files | CSS-8 |

New commits start with the story ID, e.g. `CSS-9 add deploy job`.

## What
- Downstream: `POST {app.downstream.base-url}/notifications` after the status change is committed. Side effect, not a required check: **a timeout completes the action**, the case stays `Resolved`, the client gets 200. 503 and 422 do not apply to resolve
- `RestClient` built from `DownstreamProperties` (`DownstreamConfig`); connect and read timeout are `app.downstream.timeout` (`2s` in dev). The 200 ms value exists only in the socket test
- `HttpCaseNotifier`: timeout, 429 and 5xx → `DownstreamUnavailable`; other 4xx → `DownstreamRejected`. Both in `domain`, no Spring import. POST is sent once, no retry. No read to retry
- `CaseService`: notification runs after commit; both domain errors are caught and logged; a second resolve of a resolved case returns it and does not call the notifier
- `CorrelationFilter` at `HIGHEST_PRECEDENCE`: one `X-Correlation-Id` (1–64 chars, no spaces, else a UUID) in the response header, MDC, every error body (incl. 401/403), the outgoing POST and the log line. The second UUID mint in `ApiErrors` is gone
- Log pattern `%5p correlationId=%X{correlationId:-}`; log lines carry ids only, no title, IIN, password or token
- Actuator exposes `health` and `info` only; `env`, `metrics`, `beans`, `heapdump` are 404
- `server.port: ${PORT:8080}`
- `Dockerfile` (Maven build stage, JRE + one jar, user `app`, no secrets), `.dockerignore`
- `.github/workflows/ci.yml`: Postgres 16, Temurin 21, `mvn -B -ntp verify` on push and pull request. The `deploy` job was added later in CSS-9 (see the Deploy update below)
- `CHANGELOG.md` with Rating 2 and the freeze line
- Tests: `HttpCaseNotifierTest` (real socket: 1 s sleep vs 200 ms client, 503/429/400 posted once, outgoing header), `CaseServiceDownstreamTest` (timeout, 503 and 400 still resolve; second resolve does not notify), `CaseControllerWebTest` (one id in header and body, 65-char header replaced, 403 uses the filter id)
- Green Actions verify: https://github.com/assiyaaas/bank-case/actions/runs/47501843548
- Checked on a laptop: `docker run` with prod env vars against host PostgreSQL → `/actuator/health` 200 `{"status":"UP"}`, `/actuator/env` 404, `/actuator/heapdump` 404, process user `app`

## PR checklist
- [x] Story IDs in the title
- [x] Same product as Labs 1–5. Downstream section names the call, complete vs fail, and the row afterwards
- [x] `RestClient` from `DownstreamProperties`. Both timeouts are that `Duration`. Dev yaml is still `2s`
- [x] Timeout and 429/5xx → unavailable type. Other 4xx → rejected type. Both types live in `domain`. Side effect: both are caught, success status stays
- [x] Socket test: one-second sleep, 200ms client, unavailable type. 503 mock: call count is 1
- [x] Side effect → success status, no second call
- [x] `CorrelationFilter` at `HIGHEST_PRECEDENCE`. Advice and 401/403 read MDC. Outbound POST repeats the header
- [x] Log pattern has `correlationId=%X{correlationId:-}`. The line has no title, IIN, password, or bearer token
- [x] `/actuator/health` and `/actuator/info` only. `metrics`, `env`, and `heapdump` are 404
- [x] `Dockerfile` is a JRE and one jar, user `app`, no secret. `.dockerignore` excludes `target` and `.env`
- [x] `server.port` is `${PORT:8080}`. Local `docker run` health is 200 via `host.docker.internal`
- [x] `ci.yml`: Postgres 16, Temurin 21, `mvn -B -ntp verify`. A `deploy` job runs only on main after verify (CSS-9)
- [x] Local container health is 200. Local `env` is 404. README has the `docker run` command and the Actions run. Public host: https://bank-case-management.onrender.com (CSS-9, CSS-10)
- [x] `CHANGELOG.md` lists Rating 2 and "bug fixes only". No new endpoint after local health works
- [x] `mvn -q verify` is green. Lab 3 counts and Lab 4 statuses still hold. No `target/` in git

## Deploy update (CSS-9, CSS-10, CSS-11, CSS-12)
- CD: second job `deploy` in `ci.yml`. It runs only on a push to `main` and only after `verify` is green. It POSTs the Render deploy hook from the GitHub secret `RENDER_DEPLOY_HOOK`. Auto-deploy on Render is off
- Server: one Docker web service and one PostgreSQL 16 database on Render, profile `prod`. Public URL: https://bank-case-management.onrender.com
- Database `bank-case-db` created 2026-12-12 (free plan, deleted on 2027-01-11)
- Env var names are in the README Deploy section; the values are only in the Render dashboard
- Prod users `nargiz` and `asiya` get their `{bcrypt}` hashes from env vars, not from git
- CSS-11: request and response records moved into the `dto` package; CHANGELOG names the Render URL
- CSS-12: README and PR notes point to the `bank-case` repository

### Checklist
- [x] Story IDs in the title
- [x] CD runs only after green `verify`, only on `main`. A red `main` does not deploy
- [x] Deploy hook is a GitHub secret, not in the workflow file
- [x] Public `/actuator/health` is 200 UP; `/actuator/env` and `/actuator/heapdump` are 404
- [x] The page at `/` is ours, login works, OFFICER gets 403 on resolve, SUPERVISOR resolves
- [x] No new endpoint, table or role after the freeze
