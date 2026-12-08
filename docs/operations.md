# Operations

How to configure, run, ship and debug AffiliateLink. Local setup commands are in the
[README Quick start](../README.md#quick-start); this file covers what the README doesn't.

## 1. Environment variables

`application.yaml` imports `.env` from the working directory (`optional:file:.env[.properties]`);
`compose.yaml` reads the same file. Template: [`.env.example`](../.env.example). `.env` is git-ignored.

| Key | Required | Example / default | Purpose |
|---|---|---|---|
| `DATABASE_NAME` | Yes (dev) | `affiliatelink` | Database created by the `postgres` service in `compose.yaml` |
| `DATABASE_USER` | Yes (dev) | `postgres` | Its user |
| `DATABASE_PASSWORD` | Yes (dev) | `postgres` | Its password |
| `JWT_SECRET` | Yes | ≥ 32 random chars | HS256 signing key (`jwt.secret`); startup fails if missing |
| `AFFILIATE_IP_HASH_SECRET` | Yes, **planned** (FND story) | ≥ 32 random chars | HMAC key for click IP hashing (D-13). Changing it breaks the 10-minute billable lookup for recent clicks only |
| `SPRING_DATASOURCE_URL` / `_USERNAME` / `_PASSWORD` | Yes (prod) | `jdbc:postgresql://db:5432/affiliatelink` | Needed outside dev: the Docker Compose integration is an optional dependency and is not in the packaged jar |

Non-secret settings stay in `application.yaml`: port `8081`, token lifetimes
(`jwt.access-expiration-ms` 15 min, `jwt.refresh-expiration-ms` 7 days), log file
`logs/affiliatelink.log`. Planned: `affiliate.postback.rate-limit.per-minute`,
`affiliate.public-base-url`, `server.forward-headers-strategy: native` (D-27).

## 2. Build & deploy

No Dockerfile or CI workflow exists in the repo yet (`TODO(verify)` when added).

```bash
./mvnw clean verify                     # tests + JaCoCo report (Docker needed for Testcontainers)
java -jar target/affiliateLink-0.0.1-SNAPSHOT.jar
```

Production checklist:
- PostgreSQL reachable; Flyway applies pending `V*` migrations at startup, then Hibernate validates
  the schema (`ddl-auto: validate`) — a mismatch stops the app instead of corrupting data.
- Set the env vars above; generate secrets with `openssl rand -base64 48`.
- Health: `GET /actuator/health` (Spring Boot Actuator, default exposure).
- **Run a single instance** until ADR-0004 is revisited: postback rate limits are kept in memory.
- Behind a reverse proxy, keep `X-Forwarded-For` set by the proxy (D-27), otherwise every click looks
  like the proxy's IP and almost nothing is billable.
- Event publications are stored in `event_publication`; incomplete ones are resubmitted by Spring
  Modulith, so a crash between a commit and a listener does not lose the cascade.

## 3. Runbook

| Symptom | Likely cause | Fix |
|---|---|---|
| Startup: `Could not resolve placeholder 'JWT_SECRET'` | No `.env` in the working directory | `cp .env.example .env`, fill values, run from the project root |
| Startup: port `5436` already allocated | Another Postgres/container uses it | Stop it, or change the host port in `compose.yaml` |
| Startup: Flyway `Validate failed … checksum mismatch` | A merged migration file was edited | Revert the edit; put the change in a new `V<n+1>__*.sql`. Dev only: drop the volume and restart |
| Startup: `Schema-validation: missing table/column` | Entity changed without a migration | Add the migration; never switch `ddl-auto` to `update` |
| Every call returns 401 | Access token expired (15 min) or `JWT_SECRET` changed | `POST /api/auth/refresh` or log in again |
| 403 on own resource | Wrong role token, or id in URL belongs to another user (ownership) | Check the token's role and the resource owner |
| `ModularityTest` fails | A module imports another module's non-`api` package, or a cycle appeared | Expose what's needed in `*.api` (ADR-0002); never import `entity`/`service` across modules |
| Integration tests fail with `Could not find a valid Docker environment` | Docker Desktop not running | Start Docker, or run the non-Docker test list from the README |
| Suspension/pause didn't cascade | Listener failed after commit | `SELECT * FROM event_publication WHERE completion_date IS NULL;` read the app log for the listener exception, fix, restart (incomplete events are resubmitted) |
| Postback 409 "budget" while the dashboard shows money left | Remaining is less than one payout (D-19) | Expected; refuse a pending commission or create a new campaign |
| Postback 429 | Advertiser over its per-minute limit | Wait `Retry-After` seconds; raise `affiliate.postback.rate-limit.per-minute` if legitimate |
| All clicks non-billable in Postman | All requests share `127.0.0.1` | Send `X-Forwarded-For` per visitor (testing.md seed) |
| Requests slow / hanging on postbacks for one campaign | Long transaction holding the budget row lock | Look for slow code inside the reservation transaction (ADR-0001 forbids remote calls there) |
