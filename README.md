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
- **Modular Monolith (`Spring Modulith 2.1.1`):** Enforces strict package boundaries (`common`, `profile`, `offer`, `security`) verified automatically by `ModularityTest`. Cross-module calls go exclusively through `*.api` interfaces or domain events (`AdvertiserSuspended`).
- **Stateless Security + Stateful Sessions:** Short-lived HMAC-SHA256 JWT access tokens (`15 min`) paired with PostgreSQL-backed, revocable refresh tokens (`7 days`) featuring rotation and replay/theft detection.
- **Database-First Schema (`Flyway` + `ddl-auto: validate`):** Versioned SQL migrations (`V1`–`V6`) with Hibernate validation at startup.
- **RFC 7807 Error Contract:** Both `GlobalExceptionHandler` (MVC layer) and `SecurityConfig` (filter-chain `401`/`403`) return `application/problem+json` `ProblemDetail` payloads.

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
flowchart LR
    Client["HTTP Client (Postman / Frontend)"] -->|"REST JSON + Bearer JWT"| SecChain

    subgraph SecurityModule["security module"]
        SecChain["SecurityConfig (FilterChain + 401/403)"]
        JwtFilter["JwtAuthenticationFilter (OncePerRequestFilter)"]
        AuthCtrl["AuthController (/api/auth/*)"]
        AuthSvc["AuthService + JwtService"]
        SecChain --> JwtFilter --> AuthCtrl --> AuthSvc
    end

    subgraph ProfileModule["profile module"]
        ProfApi["profile.api (ProfileAuthApi, ProfileRegistrationApi, AdvertiserApi, PublisherApi)"]
        ProfCtrl["ProfileController (/api/admin/profiles), AdvertiserController, PublisherController"]
        ProfSvc["ProfileAdminService, AdvertiserService, PublisherService"]
        ProfCtrl --> ProfSvc
        ProfSvc --> ProfApi
    end

    subgraph OfferModule["offer module"]
        OfferCtrl["OffreController (/api/offres), CampaignController (/api/campaigns)"]
        OfferSvc["OffreService (Ownership + Specs), CampaignService"]
        OfferListener["AdvertiserSuspendedListener"]
        OfferCtrl --> OfferSvc
    end

    subgraph CommonModule["common module (open)"]
        Common["AuthenticatedUser, Role, Niche, GlobalExceptionHandler"]
    end

    DB[("PostgreSQL (Flyway V1-V6)")]

    JwtFilter -->|"loads UserDetails"| ProfApi
    AuthSvc -->|"registers & authenticates"| ProfApi
    OfferSvc -->|"verifies advertiser status"| ProfApi
    ProfSvc -.->|"publishes AdvertiserSuspended"| OfferListener

    SecurityModule --> CommonModule
    ProfileModule --> CommonModule
    OfferModule --> CommonModule

    AuthSvc --> DB
    ProfSvc --> DB
    OfferSvc --> DB
```

---

## Key Modules & Project Structure

| Module | Base Path | Allowed Dependencies | Responsibilities |
| :--- | :--- | :--- | :--- |
| **`common`** | [`common`](src/main/java/ma/youcode/affiliatelink/common) | *(open)* | Shared enums (`Role`, `Niche`), `AuthenticatedUser`, custom exceptions, `GlobalExceptionHandler` (`ProblemDetail`) |
| **`profile`** | [`profile`](src/main/java/ma/youcode/affiliatelink/profile) | `common` | `Profile` (`JOINED` inheritance: `Advertiser`, `Publisher`, `Admin`), admin status transitions, `AdvertiserSuspended` event, `profile.api` |
| **`offer`** | [`offer`](src/main/java/ma/youcode/affiliatelink/offer) | `common`, `profile :: api` | `Offre`, `Campaign`, `Tag`, dynamic `Specification` search, offer ownership enforcement, `AdvertiserSuspendedListener` |
| **`security`** | [`security`](src/main/java/ma/youcode/affiliatelink/security) | `profile::api`, `common` | `SecurityConfig`, `JwtAuthenticationFilter`, `JwtService`, `RefreshToken`, `/api/auth/{register/*, login, refresh, logout}` |
| **`affiliate`** *(in progress)* | `affiliate` | `common`, `profile :: api`, `offer :: api` | Participations & links, click tracking, postbacks, commissions, budget ledger — see [spec](docs/spec.md) |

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

## Hardest Engineering Challenges & Solutions

### 1. Stateless Access + Replay-Safe Refresh Rotation Without Breaking Modulith Boundaries
- **Challenge:** Keep `accessToken` verification stateless (`OncePerRequestFilter`) while supporting immediate session revocation on logout/suspension, detecting stolen refresh-token replays, and ensuring `security` never touches `profile` JPA internals.
- **Solution:**
  - `profile.api` exposes `ProfileAuthApi` (`ProfileAuthDto`) and `ProfileRegistrationApi`, keeping cross-module coupling strictly one-way (`security -> profile::api`).
  - `AuthService.refresh(...)` ([`AuthService.java`](src/main/java/ma/youcode/affiliatelink/security/service/AuthService.java#L92-L116)) rotates refresh tokens and uses `@Transactional(noRollbackFor = AuthenticationException.class)` so that when a revoked token is replayed, `revokeAllActiveByProfileId(...)` commits to PostgreSQL even though `GlobalExceptionHandler` returns `401`.
  - `JwtAuthenticationFilter` ([`JwtAuthenticationFilter.java`](src/main/java/ma/youcode/affiliatelink/security/JwtAuthenticationFilter.java)) runs before `UsernamePasswordAuthenticationFilter`, catches upstream `JwtException`s (which sit above `ExceptionTranslationFilter`), and is disabled from Tomcat's root filter chain via `FilterRegistrationBean.setEnabled(false)` in [`SecurityConfig.java`](src/main/java/ma/youcode/affiliatelink/security/SecurityConfig.java#L86-L91).

### 2. Eliminating Offer IDOR (BOLA) Without Extra Database Lookups
- **Challenge:** Prevent an `ADVERTISER` from creating offers under another brand's `advertiserId` or mutating/deleting another brand's offers.
- **Solution:** `UserDetailsServiceImpl` returns [`AuthenticatedUser.java`](src/main/java/ma/youcode/affiliatelink/common/security/AuthenticatedUser.java) (`id`, `email`, `role`, `accountNonLocked`) in `common.security`. [`OffreController.java`](src/main/java/ma/youcode/affiliatelink/offer/controller/OffreController.java) injects `@AuthenticationPrincipal AuthenticatedUser currentUser`, passes `currentUser.id()` into [`OffreService.java`](src/main/java/ma/youcode/affiliatelink/offer/service/OffreService.java) (ignoring client-supplied owner IDs), and enforces `assertOwnership(...)` (`AccessDeniedException` → `403`).

---

## Testing & Quality

- **Architecture Verification:** `ModularityTest` (`ApplicationModules.of(AffiliateLinkApplication.class).verify()`)
- **Production & Observability Suite:** `ExternalizedConfigTest` (prod secret enforcement & `@Validated` rules), `AffiliateMetricsTest` (`SimpleMeterRegistry` + `p95` histograms), `ActuatorIntegrationTest` (probes + `/actuator` RBAC)
- **Security & Auth Suite:** `JwtServiceTest`, `JwtAuthenticationFilterTest`, `AuthServiceTest`, `AuthControllerTest` (`@WebMvcTest`), `RoleAccessTest`
- **Module Unit, Slice & Integration Tests:** `OfferIntegrationTest`, `ProfileIntegrationTest`, `ProfileModuleVerificationTest` (PostgreSQL via Testcontainers `1.21.4`)

Run the full test suite (requires Docker for Testcontainers integration tests):
```bash
./mvnw test
```

Run the security & modularity tests (no Docker required):
```bash
./mvnw test "-Dtest=RoleAccessTest,JwtServiceTest,JwtAuthenticationFilterTest,AuthServiceTest,AuthControllerTest,OffreServiceTest,OffreControllerTest,ModularityTest"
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

