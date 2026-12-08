# AffiliateLink — Modular Affiliate Marketing Platform API

> A Spring Modulith REST API for managing affiliate advertisers, publishers, offers, and campaigns with stateless JWT authentication, refresh-token rotation, and role-based access control.

![Java](https://img.shields.io/badge/Java-17-orange?logo=openjdk)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1.1-6DB33F?logo=springboot)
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
| **Framework** | Spring Boot `4.1.1` (`spring-boot-starter-webmvc`, `validation`, `actuator`) |
| **Modularity & Events** | Spring Modulith `2.1.1` (`spring-modulith-starter-jpa`, `insight`) |
| **Security & Auth** | Spring Security, `jjwt` `0.12.6` (HS256), `BCryptPasswordEncoder` |
| **Persistence & Migrations** | Spring Data JPA / Hibernate (`ddl-auto: validate`), PostgreSQL, Flyway |
| **Mapping & Boilerplate** | MapStruct `1.6.3`, Lombok (`lombok-mapstruct-binding` `0.2.0`) |
| **Testing & Quality** | JUnit 5, Spring Boot Test Slices, Testcontainers `1.21.4` (PostgreSQL), JaCoCo, SonarQube |
| **Local Infra & API Tools** | Docker Compose (`postgres:latest`), Postman (`postman/affiliateLink.postman_collection.json`) |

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

### 1. Configure Environment Variables
Create a `.env` file in the project root from the template (imported automatically by `application.yaml` via `optional:file:.env[.properties]`; every key is described in [docs/operations.md](docs/operations.md)):

```bash
cp .env.example .env
```

```dotenv
DATABASE_NAME=affiliatelink
DATABASE_USER=postgres
DATABASE_PASSWORD=postgres
JWT_SECRET=replace-with-a-random-secret-at-least-32-characters-long
```

### 2. Start PostgreSQL & Run the Application
Spring Boot Docker Compose (`compose.yaml`) starts PostgreSQL on port `5436`, and Flyway applies migrations `V1`–`V6` automatically (including seeding `admin@affiliatelink.local` / `Admin123!` in `V6`):

```bash
./mvnw spring-boot:run
```

On Windows PowerShell:
```powershell
.\mvnw.cmd spring-boot:run
```

### 3. Local Endpoints & Postman
- **Base URL:** `http://localhost:8081`
- **Actuator Health:** `http://localhost:8081/actuator/health`
- **Postman Collection:** Import [affiliateLink.postman_collection.json](postman/affiliateLink.postman_collection.json) (includes pre-request scripts, token auto-capture on `/api/auth/login` and `/api/auth/refresh`, and role/error assertions).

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

