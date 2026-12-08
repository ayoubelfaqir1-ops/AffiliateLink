# Testing

## 1. Strategy

| Level | Tool | Covers | Example |
|---|---|---|---|
| Unit | JUnit 5 + Mockito | Service rules, ordering of checks, amounts, time windows (`Clock.fixed`) | `ConversionServiceTest` |
| Web slice | `@WebMvcTest` + `@Import(SecurityConfig…)` | Status codes, ProblemDetail, role rules, principal from token | existing `RoleAccessTest` |
| Repository | `@DataJpaTest` (H2) | Derived queries only — **not** locking or PostgreSQL-specific SQL | existing `CampaignRepositoryTest` |
| Integration | `@SpringBootTest` extending `support/AbstractPostgresContainerTest` (Testcontainers) | Locks, unique constraints, Flyway `V7`, events end to end | existing `OfferIntegrationTest` |
| Architecture | `ModularityTest` | Module boundaries (R-41) | existing |
| Manual / demo | Postman `postman/affiliateLink.postman_collection.json` | Scenarios S-01.. in order | folder per feature |

Integration tests need Docker running. Commands: [README Quick start](../README.md#quick-start).

## 2. Naming rule = traceability

Every test's `@DisplayName` starts with the rule it proves:

```java
@DisplayName("R-23: two concurrent postbacks on the last 50 MAD → one 201, one 409, committed = budget")
```

Find the tests for a rule, and list rules that have none (Git Bash / Linux / macOS):

```bash
grep -rn '"R-23:' src/test
for r in $(grep -o 'R-[0-9][0-9]' docs/spec.md | sort -u); do grep -rq "\"$r:" src/test || echo "$r has no test"; done
```

PowerShell: `Get-ChildItem src/test -Recurse -Filter *.java | Select-String '"R-23:'`

A rule is Done when it has ≥1 named test **and** its Postman case passes. There is no separate
traceability matrix to maintain.

## 3. Seed dataset

Names come from the brief; reuse them in `TestDataFactory`, integration tests and Postman variables.

| Name | Type | State | Notes |
|---|---|---|---|
| Kenza | Admin | — | the seeded admin `admin@affiliatelink.local` (V6) |
| Amine | Publisher | ACTIVE | the main publisher |
| Nora | Publisher | PENDING | join refused (R-02) |
| Salma | Advertiser | ACTIVE | owns the three campaigns below |
| Karim | Advertiser | ACTIVE | owns "Baskets" |
| Crème solaire | Campaign of Salma | ACTIVE | CPA_FIXED 50 MAD, budget 1 000 |
| Sérum éclat | Campaign of Salma | ACTIVE | CPC 400 MAD, budget 1 000 |
| Masque argile | Campaign of Salma | PAUSED | join refused (R-03) |
| Baskets | Campaign of Karim | ACTIVE | CPL 20 MAD, budget 500 — cross-brand checks |
| Old click | Click on Amine's "Crème solaire" link | 31 days old | R-15; insert with a fixed `Clock` in tests, by SQL in Postman demo DB |
| Visitor A / B / C | IPs `203.0.113.10`, `.11`, `.12` | — | Postman sends them as `X-Forwarded-For` (honoured from localhost once D-27 is in place); otherwise every Postman call is the same visitor |

## 4. End-to-end scenarios (Postman flow, run in order)

`S-01..S-07` = the brief's demo path (features 1–6). `S-1x..` = the feature scenarios. Time-based
steps (2 min / 15 min / 30 days) are proven by unit tests with a fixed `Clock`; in Postman they are
marked *manual* or use the seeded old click.

| S | Request | Precondition | Expected | Rules |
|---|---|---|---|---|
| S-01 | Amine `POST /api/v1/campaigns/{crème}/participations` | seed | 201, unique `affiliateLink` | R-01..R-05 |
| S-02 | Visitor A `GET /r/{code}` | S-01 | 302 to landing URL with `aff_click_id`; click stored | R-06, R-08, R-09 |
| S-03 | Salma `POST /api/v1/postbacks {clickId, CMD-1001, SALE}` | S-02 | 201; commission 50 EN_ATTENTE; remaining 950 | R-12, R-20..R-22 |
| S-04 | Salma resends S-03 | S-03 | 200; no new conversion/commission; remaining 950 | R-12 |
| S-05 | Salma `PATCH /api/v1/commissions/{id} {VALIDER}` | S-03 | 200, VALIDEE | R-26, R-28 |
| S-06 | Amine `GET /api/v1/dashboard/publisher` | S-05 | 1 click, 1 conversion, 50 validated | R-30 |
| S-07 | Salma `GET /api/v1/dashboard/advertiser` | S-05 | 1 click, 1 conversion, 50 committed / 1 000 | R-31 |
| S-10 | Nora joins "Crème solaire" | seed | 409 | R-02 |
| S-11 | Amine joins "Crème solaire" again | S-01 | 409 | R-04 |
| S-12 | Salma joins a campaign | seed | 403 | R-01 |
| S-13 | Amine joins "Masque argile" | seed | 409 | R-03 |
| S-14 | `GET /r/unknown123` | — | 404, no click | R-07 |
| S-15 | Visitor A reopens after 2 min *(manual)* | S-02 | 302, new `aff_click_id`, non-billable | R-10 |
| S-16 | Visitor A reopens 15 min after first click *(manual)* | S-02 | 302, billable | R-10 |
| S-17 | Salma postback, unknown `clickId` | — | 404 | R-13 |
| S-18 | Salma postback on a "Baskets" click | Amine joined Baskets + 1 click | 403 | R-14 |
| S-19 | Salma postback on the old click | seed | 409 | R-15 |
| S-20 | Salma `type: SIGNUP` on "Crème solaire" | S-02 | 409 | R-16 |
| S-21 | Amine postback | — | 403 | R-11 |
| S-22 | Amine joins "Sérum éclat"; Visitor A clicks | seed | 302; commission 400; remaining 600 | R-19 |
| S-23 | Visitor A reclicks within 10 min | S-22 | 302; no commission; remaining 600 | R-10, R-19 |
| S-24 | Visitor B clicks | S-23 | 302; commission 400; remaining 200; `BudgetEpuise` | R-25 |
| S-25 | (event) campaign PAUSED, participations off; Visitor C clicks | S-24 | 404, no commission | R-37, R-38, R-07 |
| S-26 | Salma declares CMD-1002 | S-02 | 201; remaining 900 | R-20 |
| S-27 | Amine / Karim `PATCH` CMD-1002's commission | S-26 | 403 / 403 | R-28 |
| S-28 | Salma `REFUSER` with motif "commande annulée" | S-26 | 200 REFUSEE; remaining 950 | R-27, R-29 |
| S-29 | Salma `VALIDER` the refused commission | S-28 | 409 | R-26 |
| S-30 | Amine calls `GET /api/v1/dashboard/advertiser/campaigns/{crème}` | — | 403 | R-32 |
| S-31 | Salma sends 6 postbacks within a minute (limit 5) | demo profile | 5× 200, 6th 429 + `Retry-After` | R-34, R-35 |
| S-32 | Karim posts during S-31 | S-31 | processed normally | R-36 |
| S-33 | Kenza suspends Salma; Visitor opens Amine's "Crème solaire" link | S-01 | campaigns PAUSED; 404 | R-39, R-38 |
| S-34 | Amine opens his dashboard | S-33 | past commissions still listed | R-40 |

Additional Postman error checks: no token (401) on every `/api/v1` route · invalid body (400) on join /
postback / decision · `REFUSER` without motif (400) · CPA_PERCENT postback without amount (400) ·
unknown commission id (404) · `size=500` capped to 100.

## 5. Unit & integration tests to write

| Class | Nominal | Failures (rule) |
|---|---|---|
| `ParticipationServiceTest` | join creates participation + code | not publisher R-01 · publisher not active R-02 · campaign unknown/not active R-03 · duplicate R-04 · code collision retried R-05 |
| `TrackingServiceTest` | click stored, URL built with `aff_click_id` (with/without existing query) | unknown/inactive R-07 · billable window 2 min vs 15 min R-10 · IP never clear R-09 · CPC billable → commission R-19 · CPC no budget → no commission R-24 |
| `ConversionServiceTest` | 201 path | duplicate first R-12 · 404 R-13 · 403 R-14 · 30 days boundary (30 d ok, 30 d + 1 s refused) R-15 · type/model matrix R-16 · campaign paused R-17 · percent without amount R-18 |
| `BudgetServiceTest` | reserve / release update `committed` | insufficient R-24 · exhaustion published once R-25 · percent amount rounding R-21 |
| `CommissionServiceTest` | validate · refuse releases | role/owner R-28 · already decided R-26 · motif required R-27 |
| `DashboardServiceTest` | aggregates per participation/campaign | refused excluded R-30 · owner only R-32 · page size cap R-33 |
| `PostbackRateLimitInterceptorTest` | under limit passes | 6th → 429 + header R-35 · per advertiser R-36 · refill after 1 min (manual `TimeMeter`) R-34 |
| `CampaignEventsTest` (offer) | BudgetEpuise pauses ACTIVE campaign | already paused is no-op R-37 · every status path publishes R-38 · reactivation R-42 · owner-only status change R-43 |
| `AffiliateIntegrationTest` (Postgres) | demo path S-01..S-07 | concurrent budget R-23 · concurrent duplicate postback R-12 · suspension cascade R-39/R-40 (Modulith `Scenario`) |
