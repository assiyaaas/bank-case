Title: CSS-7 Spring Security, JWT and the auth page

## What
- `spring-boot-starter-security` + `spring-boot-starter-oauth2-resource-server` (no oauth2-client)
- Roles OFFICER and SUPERVISOR; locked action `POST /api/v1/bank-cases/{id}/resolve` (InProgress -> Resolved), SUPERVISOR only
- `POST /api/v1/bank-cases/{id}/take` (New -> InProgress) for both roles, so a new case can reach InProgress before it is resolved
- `POST /api/v1/auth/login`: BCrypt check, HS256 JWT, issuer `bank-case-management`, `roles` claim, 15 minutes, `expiresIn` 900
- Filter chain: login, health/info, page, springdoc open; resolve `hasRole(SUPERVISOR)` before `/api/v1/**`; `GET /api/me`; `denyAll`. CSRF off, stateless, no form login, no Basic
- 401 `UNAUTHENTICATED` / 403 `FORBIDDEN` from the filters written as `ApiError` (`SecurityErrors`); bad login is one 401 message
- `@EnableMethodSecurity` + `@PreAuthorize("hasRole('SUPERVISOR')")` on `CaseService.resolve`; actor is `Authentication.getName()`
- Forbidden status move is 409 `TRANSITION_NOT_ALLOWED` (domain `TransitionNotAllowed`, no Spring import)
- Secret `app.jwt.secret` in dev yaml, `${CSS_JWT_SECRET}` in prod, 32+ characters enforced at startup
- Auth page at `http://localhost:8080/` from `src/main/resources/static/`
- Tests: `CaseControllerWebTest` (`@WebMvcTest` with the real chain, `jwt()`), `TokenServiceTest` (issue then decode), `ApiIntegrationTest` (real login on PostgreSQL)
- On a running app: officer resolve is 403 and the status stays InProgress; supervisor resolve is 200 Resolved; after logout the page gets 401

## PR checklist
- [ ] Story IDs in the title
- [ ] Same product as Labs 1–4. Roles and the locked verb use your names
- [ ] README rules table: two roles, locked action, 401 vs 403
- [ ] `POST /api/v1/auth/login` → `accessToken`, `Bearer`, `expiresIn` 900
- [ ] HS256, your issuer, `roles` claim, 15 minutes. Bad login is one 401 message
- [ ] Missing token is 401 `UNAUTHENTICATED`. Wrong role is 403 `FORBIDDEN`. Both are `code`, `message`, `correlationId`
- [ ] Locked verb uses `Authentication.getName()`. Junior role does not call the service
- [ ] `@PreAuthorize` matches the URL rule. Domain has no Spring import
- [ ] Secret in yaml, 32+ characters, prod from `CSS_JWT_SECRET`. No secret literal in `src/main/java`
- [ ] BCrypt via `PasswordEncoder`. No `{noop}`. Dev users only on the `dev` profile
- [ ] Chain order: locked verb before `/api/v1/**`, then `denyAll`. No form login, no Basic, stateless
- [ ] Health and springdoc open. `env` and `heapdump` still closed
- [ ] `@WebMvcTest` covers 401, 403, and the senior call. One test issues a token and decodes it
- [ ] Lab 4 tests still prove 201, 400, 404, 409 with a token. `mvn -q verify` is green
- [ ] Auth page is yours, at `http://localhost:8080/`, from `src/main/resources/static/`
- [ ] Page shows junior 403 and senior success, hides the raw token, logout returns to 401
- [ ] No user table, no Docker, no `target/` in git
