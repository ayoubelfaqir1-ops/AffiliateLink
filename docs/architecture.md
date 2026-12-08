# Architecture

AffiliateLink is a **Spring Modulith modular monolith** (one deployable, one PostgreSQL database)
whose module boundaries are verified by `ModularityTest`. Rules live in [spec.md](spec.md); the
reasons behind choices live in [decisions/](decisions/README.md).

## 1. Modules

`affiliate` is **planned** (this sprint); the other four exist on `main`.

| Module | Owns | Does NOT own | Talks to |
|---|---|---|---|
| `common` (open) | `Role`, `Niche`, `AuthenticatedUser` (principal), `BusinessRuleException`, `ResourceNotFoundException`, `GlobalExceptionHandler` | Any business state | — (everyone may use it) |
| `profile` | Profiles (`Advertiser`, `Publisher`, `Admin`, JOINED inheritance), profile status `PENDING/ACTIVE/SUSPENDED` | Credentials checks, tokens, offers | Publishes `AdvertiserSuspended` (in `profile.api`); exposes `ProfileAuthApi`, `ProfileRegistrationApi`, `AdvertiserApi`, `PublisherApi` |
| `security` | `SecurityConfig`, JWT filter, `JwtService`, refresh tokens, `/api/auth/**` | Profiles (reads them via `profile.api` only) | `profile::api` (sync) |
| `offer` | Offers, tags, campaigns (budget, payout model, status machine) | Clicks, conversions, commissions, budget consumption | `profile::api` (sync); listens to `AdvertiserSuspended`, `BudgetEpuise`; publishes `CampagneMiseEnPause`, `CampagneTerminee`, `CampagneReactivee`; exposes `OfferApi` |
| `affiliate` *(planned)* | Participations, link codes, clicks, conversions, commissions, per-campaign budget ledger, rate limiting of postbacks | Campaign status and budget definition (owned by `offer`), profile status | `profile::api`, `offer::api` (sync); publishes `BudgetEpuise`; listens to campaign events |

**Event contracts live on the provider side of the dependency** (`offer.api` declares `BudgetEpuise`
even though `affiliate` publishes it) so the graph stays acyclic: `affiliate → offer → profile`.
See [ADR-0002](decisions/0002-event-contracts-in-offer-api.md).

```mermaid
flowchart LR
    security --> profileApi["profile.api"]
    offer --> profileApi
    affiliate --> profileApi
    affiliate --> offerApi["offer.api"]
    profile -. "AdvertiserSuspended" .-> offer
    affiliate -. "BudgetEpuise" .-> offer
    offer -. "CampagneMiseEnPause / Terminee / Reactivee" .-> affiliate
```

## 2. Request lifecycle

```
HTTP ─► JwtAuthenticationFilter ─► SecurityConfig rules (401/403 by role)
     ─► [PostbackRateLimitInterceptor, /api/v1/postbacks only → 429]
     ─► Controller (@Valid → 400, principal from @AuthenticationPrincipal AuthenticatedUser)
     ─► Service (@Transactional: 404 → 403 ownership → 409 rules) ─► Repository ─► PostgreSQL
     ─► after commit: Modulith events ─► @ApplicationModuleListener in other modules (async)
```

The user's id is **always** taken from the token (`AuthenticatedUser.id()`), never from a body or
query param. Profile id = advertiser/publisher id (JOINED inheritance).

## 3. Data model

Existing tables: `profile_profiles` (+ `profile_advertisers`, `profile_publishers`, `profile_admins`),
`security_refresh_tokens`, `offer_offres`, `offer_tags`, `offer_tags_offres`, `offer_campaigns`,
`event_publication` (Modulith registry). Migrations: `src/main/resources/db/migration/V1..V6`.

Planned in `V7__create_affiliate_tables.sql` (ids across modules are plain `BIGINT`, **no FK to other
modules' tables**):

```mermaid
erDiagram
    affiliate_participations ||--o{ affiliate_clicks : has
    affiliate_clicks ||--o{ affiliate_conversions : "attributed to"
    affiliate_clicks ||--o| affiliate_commissions : "CPC source"
    affiliate_conversions ||--|| affiliate_commissions : "CPL/CPA source"
    affiliate_campaign_budgets ||--o{ affiliate_commissions : "reserves for"

    affiliate_participations {
        bigint id PK
        bigint publisher_id
        bigint campaign_id
        bigint advertiser_id
        varchar code UK
        boolean active
        timestamptz joined_at
    }
    affiliate_clicks {
        bigint id PK
        uuid click_id UK
        bigint participation_id FK
        bigint campaign_id
        char ip_hash
        boolean billable
        timestamptz created_at
    }
    affiliate_conversions {
        bigint id PK
        bigint click_id FK
        bigint advertiser_id
        varchar order_id
        varchar type
        numeric amount
        timestamptz created_at
    }
    affiliate_commissions {
        bigint id PK
        bigint participation_id
        bigint publisher_id
        bigint campaign_id
        bigint advertiser_id
        bigint click_id FK
        bigint conversion_id FK
        numeric amount
        varchar status
        varchar motif
        bigint version
    }
    affiliate_campaign_budgets {
        bigint campaign_id PK
        numeric total_budget
        numeric committed
        boolean exhausted
    }
```

Non-obvious constraints:
- `UNIQUE (publisher_id, campaign_id)` on participations (R-04); `UNIQUE (code)`.
- `UNIQUE (advertiser_id, order_id)` on conversions (R-12) — the idempotence key.
- Commissions: exactly one of `click_id` / `conversion_id` is set (`CHECK`); `UNIQUE (conversion_id)`.
- Index `(participation_id, ip_hash, created_at) WHERE billable` for the 10-minute lookup (R-10).
- `advertiser_id` is copied onto participations/conversions/commissions at creation so ownership
  checks never need a cross-module call.
- `committed` is the only stored aggregate; invariant: `committed = Σ amount WHERE status IN (EN_ATTENTE, VALIDEE)`.

**Never stored (derived):** remaining budget, dashboard counts and earnings, full affiliate URL
(`affiliate.public-base-url + "/r/" + code`), clear IP addresses.

Enums: `CommissionStatus {EN_ATTENTE, VALIDEE, REFUSEE}`, `ConversionType {SIGNUP, SALE}`,
`Decision {VALIDER, REFUSER}`; existing `PayoutModel {CPC, CPL, CPA_FIXED, CPA_PERCENT}` and
`CampaignStatus {DRAFT, ACTIVE, PAUSED, ENDED}` move to `offer.api` so `affiliate` may use them.

## 4. Cross-cutting contracts

- **Errors:** `application/problem+json` (`ProblemDetail`). Filter-level 401/403 are written by
  `SecurityConfig`; everything else by `GlobalExceptionHandler`. Mapping: validation → 400,
  `ResourceNotFoundException` → 404, `AccessDeniedException` (ownership) → 403,
  `BusinessRuleException` / optimistic-lock conflict → 409, rate limit → 429 + `Retry-After`.
- **Check order:** 401 → 403 role → 429 (postback) → 400 body → *(postback: idempotence → 200)* →
  404 → 403 ownership → 409 business rules. Tests assert this order.
- **Auth:** HS256 access token (15 min, `jwt.access-expiration-ms`) + DB refresh token (7 days) with
  rotation and replay detection. Suspended profiles are locked at the filter.
- **Transactions:** services are `@Transactional(readOnly = true)` by default; writes opt in.
  Budget reservation and release happen **inside** the transaction that creates or decides the
  commission, under `SELECT … FOR UPDATE` on the campaign's budget row ([ADR-0001](decisions/0001-budget-ledger-pessimistic-lock.md)).
- **Time:** a single `Clock` bean (UTC); 10-minute and 30-day windows are computed from it.
- **Events:** published with `ApplicationEventPublisher`; consumed with `@ApplicationModuleListener`
  (async, own transaction, retried from `event_publication` if the app stops mid-way). Listeners are
  idempotent (pausing an already-paused campaign is a no-op).

## 5. Invariants (must never break)

- A campaign's committed amount never exceeds its budget (R-23).
- One conversion per (advertiser, orderId); one commission per conversion; one commission per CPC billable click.
- Status of a decided commission never changes (R-26).
- A redirect never reveals or stores a clear IP (R-09).
- No module imports another module's non-`api` package (R-41).
- Owner ids come from the token, never from the request (offer ownership, R-05, R-11).
