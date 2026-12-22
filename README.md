# AffiliateLink — Modular Affiliate Marketing Platform API

> A Spring Modulith REST API for managing affiliate advertisers, publishers, offers, and campaigns with stateless JWT authentication, refresh-token rotation, and role-based access control.

![Java](https://img.shields.io/badge/Java-17-orange?logo=openjdk)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1.2-6DB33F?logo=springboot)
![Spring Modulith](https://img.shields.io/badge/Spring%20Modulith-2.1.1-6DB33F?logo=spring)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16%2B-336791?logo=postgresql)

---

## About the Project

### Business & Product Vision
AffiliateLink connects **Advertisers** (brands publishing affiliate offers and payout campaigns) with **Publishers** (content creators promoting offers across niches such as `TECH`, `GAMING`, `BEAUTY`, `TRAVEL`, `LIFESTYLE`, `FOOD`, and `SPORT`), under **Admin** governance. Advertisers manage offers and campaign budgets/payout models (`CPC`, `CPL`, `CPA_FIXED`, `CPA_PERCENT`), while admins control profile activation and suspension.

### Technical Architecture
- **Modular Monolith (`Spring Modulith 2.1.1`):** Enforces strict package boundaries across 5 modules (`common`, `profile`, `offer`, `security`, `affiliate`) verified automatically by `ModularityTest`. Cross-module calls go exclusively through `*.api` interfaces or Transactional Outbox events (`AdvertiserSuspended`, `BudgetEpuise`, `CampagneMiseEnPause`).
- **Stateless Security + Stateful Sessions:** Short-lived HMAC-SHA256 JWT access tokens (`15 min`) paired with PostgreSQL-backed, revocable refresh tokens (`7 days`) featuring rotation and replay/theft detection.
- **Database-First Schema (`Flyway` + `ddl-auto: validate`):** Versioned SQL migrations (`V1`–`V7`) with Hibernate validation at startup.
- **RFC 7807 Error Contract:** Both `GlobalExceptionHandler` (MVC layer) and `SecurityConfig` (filter-chain `401`/`403`) return `application/problem+json` `ProblemDetail` payloads.
- **Production Readiness & Observability:** `@Validated` `dev`/`test`/`prod` profiles on a single JAR with fail-fast secret checks, JWT-secured Actuator probes, PII-free ECS JSON logs, Micrometer business metrics (`p95` histograms), and OpenTelemetry OTLP export to Grafana LGTM (`Tempo`, `Loki`, `Mimir`).

---

## Tech Stack

| Layer | Technology & Version |
| :--- | :--- |
| **Language & Runtime** | Java 17 |
| **Framework** | Spring Boot `4.1.2` (`spring-boot-starter-webmvc`, `validation`, `actuator`, `opentelemetry`) |
| **Modularity & Events** | Spring Modulith `2.1.1` (`spring-modulith-starter-jpa`, `insight`) |
| **Security & Auth** | Spring Security, `jjwt` `0.12.6` (HS256), `BCryptPasswordEncoder` |
| **Persistence & Migrations** | Spring Data JPA / Hibernate (`ddl-auto: validate`), PostgreSQL, Flyway |
| **Mapping & Boilerplate** | MapStruct `1.6.3`, Lombok (`lombok-mapstruct-binding` `0.2.0`) |
| **Observability** | ECS JSON Logs, Micrometer (`AffiliateMetrics`), OpenTelemetry OTLP, `grafana/otel-lgtm` |
| **Testing & Quality** | JUnit 5, Spring Boot Test Slices, Testcontainers `1.21.4` (PostgreSQL), JaCoCo, SonarQube |
| **Local Infra & API Tools** | Docker Compose (`postgres`, `otel-lgtm`), Postman (`postman/affiliateLink.postman_collection.json`) |

---

## High-Level System Architecture

```mermaid
flowchart TB
    Client["HTTP Client (Postman / Frontend)"] -->|"REST JSON + Bearer JWT"| Security["security · JWT Filter & /api/auth/*"]
    Security --> Core

    subgraph Core["Spring Modulith Modules (sharing common)"]
        direction TB
        Profile["profile · Users, Roles & Admin Moderation"]
        Offer["offer · Offers, Campaigns & Budgets"]
        Affiliate["affiliate · Clicks (/r/code), Postbacks & Commissions"]
        Profile <-->|"*.api & Outbox Events"| Offer
        Offer <-->|"*.api & Outbox Events"| Affiliate
    end

    Core -->|"JDBC / JPA + Flyway V1-V7"| DB[("PostgreSQL")]
    Core -.->|"OTLP (Traces · Logs · Metrics)"| Grafana["Grafana LGTM (Tempo · Loki · Mimir)"]
```

---

## Key Modules & Project Structure

| Module | Base Path | Allowed Dependencies | Responsibilities |
| :--- | :--- | :--- | :--- |
| **`common`** | [`common`](src/main/java/ma/youcode/affiliatelink/common) | *(open)* | Shared enums, `ProblemDetail` errors, business metrics, OTLP logging, and startup secret validation (e.g., [`AffiliateMetrics.java`](src/main/java/ma/youcode/affiliatelink/common/metrics/AffiliateMetrics.java)) |
| **`profile`** | [`profile`](src/main/java/ma/youcode/affiliatelink/profile) | `common` | Advertiser, publisher, and admin profiles, moderation, and `AdvertiserSuspended` events (e.g., [`ProfileAdminService.java`](src/main/java/ma/youcode/affiliatelink/profile/service/ProfileAdminService.java)) |
| **`offer`** | [`offer`](src/main/java/ma/youcode/affiliatelink/offer) | `common`, `profile :: api` | Offers, campaigns, tags, dynamic search, ownership checks, and expiration scheduling (e.g., [`OffreService.java`](src/main/java/ma/youcode/affiliatelink/offer/service/OffreService.java)) |
| **`security`** | [`security`](src/main/java/ma/youcode/affiliatelink/security) | `profile::api`, `common` | Stateless JWT auth, refresh-token rotation, and API + Actuator RBAC (e.g., [`SecurityConfig.java`](src/main/java/ma/youcode/affiliatelink/security/SecurityConfig.java)) |
| **`affiliate`** | [`affiliate`](src/main/java/ma/youcode/affiliatelink/affiliate) | `common`, `profile :: api`, `offer :: api` | Click tracking (`/r/{code}`), idempotent postbacks, budget ledger locks, and commissions (e.g., [`ConversionService.java`](src/main/java/ma/youcode/affiliatelink/affiliate/service/ConversionService.java)) |

---

## Quick Start

### 1. Required Environment Variables

Create a `.env` file for local **`dev`** (imported only by `application-dev.yml`; full reference in [`.env.example`](.env.example) and [docs/operations.md](docs/operations.md)):

```bash
cp .env.example .env
```

| Variable | `dev` | `prod` | Purpose |
|---|---|---|---|
| `DATABASE_NAME`, `DATABASE_USER`, `DATABASE_PASSWORD` | Required | — | Used by `compose.yaml` local PostgreSQL |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | — | **Required** | Production PostgreSQL connection (no defaults; startup fails if missing) |
| `JWT_SECRET` | **Required** | **Required** | HS256 signing key (≥ 32 chars; startup fails if missing or too short) |
| `AFFILIATE_IP_HASH_SECRET` | **Required** | **Required** | HMAC-SHA256 key for visitor IP hashing (startup fails if missing) |
| `AFFILIATE_PUBLIC_BASE_URL` | Default `http://localhost:8081` | **Required** | Public base URL for generated `/r/{code}` affiliate links |
| `AFFILIATE_ATTRIBUTION_WINDOW` | Default `30d` | Default `30d` | Max click age accepted by postbacks |
| `AFFILIATE_CLICK_DEDUP_WINDOW` | Default `10m` | Default `10m` | Cooldown between billable clicks per visitor/link |
| `AFFILIATE_POSTBACK_RATE_LIMIT_PER_MINUTE` | Default `60` | Default `60` | Per-advertiser postback limit per minute |
| `OTEL_EXPORTER_OTLP_ENDPOINT` | Default `http://localhost:4318` | Optional override | Base URL for OTLP traces, logs, and metrics |

---

### 2. Run Each Profile (Single JAR)

Build the single JAR once:

```bash
./mvnw clean package -DskipTests
```

- **`dev` profile (default):** Imports `.env`, starts `postgres` + `grafana/otel-lgtm` via `compose.yaml`, and applies Flyway migrations `V1`–`V7` (seeded admin: `admin@affiliatelink.local` / `Admin123!`):
  ```bash
  ./mvnw spring-boot:run
  # or on Windows PowerShell:
  .\mvnw.cmd spring-boot:run
  # or from the JAR:
  java -jar target/affiliateLink-0.0.1-SNAPSHOT.jar
  ```

- **`test` profile:** Disables Docker Compose and enables `DEBUG` application logs (supply DB + secrets via env vars or run Maven tests which use `src/test/resources/application.yml`):
  ```bash
  java -jar target/affiliateLink-0.0.1-SNAPSHOT.jar --spring.profiles.active=test
  ```

- **`prod` profile:** Disables `.env` import and Docker Compose, enables graceful shutdown, and **refuses to start** if `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`, `AFFILIATE_PUBLIC_BASE_URL`, or `AFFILIATE_IP_HASH_SECRET` is missing:
  ```bash
  SPRING_PROFILES_ACTIVE=prod java -jar target/affiliateLink-0.0.1-SNAPSHOT.jar
  ```

---

### 3. Local Endpoints, Actuator & Grafana

- **Base URL:** `http://localhost:8081`
- **Public Health Probes (no token):** `/actuator/health`, `/actuator/health/liveness`, `/actuator/health/readiness`
- **Admin Actuator Endpoints (`ROLE_ADMIN` JWT required):** `/actuator/info`, `/actuator/metrics`, and full `/actuator/health` details
- **Postman Collection:** Import [affiliateLink.postman_collection.json](postman/affiliateLink.postman_collection.json) (auto-captures JWTs on `/api/auth/login` and `/api/auth/refresh`).

#### Open Grafana (`grafana/otel-lgtm`)
1. With the `dev` profile running (`compose.yaml` starts `otel-lgtm` on ports `3000` / `4318`), open **http://localhost:3000**.
2. Sign in with **`admin` / `admin`**.
3. **Business Dashboard:** Open **Dashboards → AffiliateLink → AffiliateLink — Business Observability** (auto-loaded from [affiliatelink-dashboard.json](observability/grafana/dashboards/affiliatelink-dashboard.json); you can also import that JSON manually in **Dashboards → Import**).
4. **Trace-to-Logs (Tempo → Loki):** Go to **Explore → Tempo**, filter by `Service Name = affiliateLink`, open a `POST /api/v1/postbacks` trace (`affiliate.postback.process`), and click **Logs for this span** to jump straight to the matching **Loki** logs via `traceId`.

---

## Why This Stack & Design

- **Spring Modulith over a classic monolith or microservices:** A classic monolith drifts into spaghetti imports; microservices add network latency and ops overhead too early. Spring Modulith enforces strict module boundaries (`ModularityTest`) and Transactional Outbox events inside one deployable JAR—leaving clean seams if a module ever needs extracting.
- **PostgreSQL + Flyway (`ddl-auto: validate`) over MySQL / `ddl-auto: update`:** PostgreSQL gives native `INSERT ... ON CONFLICT DO NOTHING` (for race-free idempotent postbacks) and reliable `SELECT ... FOR UPDATE` row locks, while Flyway + `validate` catches schema drift before startup instead of silently mutating production tables.
- **Pessimistic (`FOR UPDATE`) on budgets vs. Optimistic (`@Version`) on commissions ([ADR-0001](docs/decisions/0001-budget-ledger-pessimistic-lock.md)):** Many concurrent postbacks target the same campaign budget, where optimistic locking would cause retry failures; `PESSIMISTIC_WRITE` queues them cleanly, while rare commission decisions use lightweight `@Version`.
- **Bounded-enum metrics + `p95` over raw IDs + averages:** Unique IDs (`orderId`, `clickId`) stay in PII-free ECS logs and Tempo trace spans (`Observation`), while `AffiliateMetrics` uses fixed enums (bounded RAM) and `p95` histograms so slow lock queues aren't hidden by averages.

---

## Hardest Engineering Challenges & Solutions

### 1. Stateless Access + Replay-Safe Refresh Rotation Without Breaking Modulith Boundaries
- **Challenge:** Keep `accessToken` checks stateless while supporting immediate logout revocation, stolen refresh-token replay detection, and zero JPA coupling between `security` and `profile`.
- **Solution:** `security` talks to `profile` strictly through `profile.api`, disables root Tomcat registration for the JWT filter so errors flow through Spring Security cleanly, and uses `@Transactional(noRollbackFor = AuthenticationException.class)` in [`AuthService.java`](src/main/java/ma/youcode/affiliatelink/security/service/AuthService.java#L92-L116) so replayed tokens revoke all active sessions even when returning `401`.

### 2. Eliminating Offer IDOR (BOLA) Without Extra Database Lookups
- **Challenge:** Prevent an `ADVERTISER` from creating, editing, or deleting offers belonging to another brand.
- **Solution:** The authenticated principal carries the user's `id` and `role` directly in the security context, so controllers pass `currentUser.id()` into [`OffreService.java`](src/main/java/ma/youcode/affiliatelink/offer/service/OffreService.java) (ignoring any client-supplied owner ID) and enforce ownership (`403` on mismatch).

---

## Testing & Quality

- **Architecture Verification:** Enforces strict module boundaries via Spring Modulith (e.g., [`ModularityTest.java`](src/test/java/ma/youcode/affiliatelink/architecture/ModularityTest.java)).
- **Concurrency & Idempotency (Testcontainers):** Verifies budget row locks, optimistic commission checks, and duplicate postback safety against real PostgreSQL (e.g., [`BudgetConcurrencyIntegrationTest.java`](src/test/java/ma/youcode/affiliatelink/affiliate/BudgetConcurrencyIntegrationTest.java)).
- **Production & Observability:** Tests fail-fast prod secret validation, `p95` metrics histograms, and `/actuator` RBAC (e.g., [`ExternalizedConfigTest.java`](src/test/java/ma/youcode/affiliatelink/ExternalizedConfigTest.java)).
- **Security & Module Slices:** Covers JWT auth, role/ownership access, and module workflows (e.g., [`RoleAccessTest.java`](src/test/java/ma/youcode/affiliatelink/security/RoleAccessTest.java)).
- **CI Pipeline:** [`.gitlab-ci.yml`](.gitlab-ci.yml) runs unit, security, config, metrics, and modularity suites and packages the JAR on Java 17.

Run the full test suite (requires Docker for Testcontainers integration tests):
```bash
./mvnw test
```

Run fast unit or architecture tests without Docker (example):
```bash
./mvnw test "-Dtest=ModularityTest,RoleAccessTest"
```

---

## Documentation

| Doc | Read it when you want to… |
|---|---|
| [docs/spec.md](docs/spec.md) | Know what the affiliate module must do: actors, features F-xx, acceptance criteria, rules R-xx |
| [docs/architecture.md](docs/architecture.md) | Understand module boundaries, data model, error/auth/transaction contracts, invariants |
| [docs/decisions/](docs/decisions/README.md) | Know why something is built this way (decision log + ADRs) |
| [docs/planning.md](docs/planning.md) | Plan or pick up Jira work: epics, stories, DoR/DoD, conventions ([CSV import](docs/jira-import.csv)) |
| [docs/testing.md](docs/testing.md) | Write or find tests, seed data, Postman scenarios S-xx |
| [docs/operations.md](docs/operations.md) | Configure env vars, deploy, or debug a failure |

`docs/concepts/`, `docs/challenges/` and `docs/interview/` are personal learning notes, not project documentation.

