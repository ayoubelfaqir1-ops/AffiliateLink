# AffiliateLink — Functional Spec (source of truth for rules)

> Scope of this version: the **affiliate module** (sprint brief "le module affiliate", features 1–8)
> plus the changes it needs in `offer`. Modules already merged (`profile`, `offer`, `security`) are
> described in [architecture.md](architecture.md); their rules are in the code and tests.
> Every assumption not imposed by the brief is logged in [decisions/README.md](decisions/README.md).

## 1. Goal & actors

Publishers join advertisers' campaigns, get a tracked link, and earn a commission per billable click
(CPC) or per declared signup/sale (CPL/CPA), without any campaign ever exceeding its budget.

| Actor | Can | Cannot |
|---|---|---|
| Visitor (anonymous) | Open an affiliate link and be redirected | Anything else |
| Publisher (`ROLE_PUBLISHER`, e.g. Amine) | Join an active campaign; see own participations, clicks, conversions, commissions | Declare conversions; decide commissions; see other publishers' or advertisers' data |
| Advertiser (`ROLE_ADVERTISER`, e.g. Salma) | Declare conversions (postback) on own campaigns; validate/refuse own campaigns' commissions; see own campaigns' performance | Join campaigns; act on another brand's clicks, commissions or dashboards |
| Admin (`ROLE_ADMIN`, e.g. Kenza) | Suspend/activate profiles (existing feature) — which cascades to campaigns and links | Declare conversions or decide commissions |
| Platform (CTO view) | Rate-limits postbacks, keeps modules consistent through events | — |

## 2. Scope

**In scope:** participation, click tracking & redirect, postback, commissions & budget, commission
decisions, dashboards, postback rate limiting, cross-module events.

**Out of scope:** paying publishers (payouts, invoices), currency other than MAD, fraud scoring beyond
the 10-minute rule, editing a campaign's budget after creation (no such endpoint exists),
multi-instance rate limiting, a frontend.

**Assumptions** (all `Proposed`, see decisions log): new endpoints use `/api/v1`; "archived" = `ENDED`;
the brief's French status/event names are kept so the demo vocabulary matches the code.

## 3. Glossary

| Term | Meaning |
|---|---|
| Participation | A publisher's membership in one campaign; owns one link code. Active or deactivated. |
| Link code | Short random code in `/r/{code}`; identifies the participation. |
| Click | One visit through a link; carries a random UUID `clickId` sent to the brand as `aff_click_id`. |
| Billable click | First click from an IP hash on a link within 10 minutes; only billable clicks pay in CPC. |
| Postback | Server-to-server call by the brand declaring a conversion for a `clickId`. |
| Conversion | A declared signup (`SIGNUP`) or sale (`SALE`), unique per (advertiser, `orderId`). |
| Commission | Money owed to a publisher: `EN_ATTENTE` → `VALIDEE` or `REFUSEE`. |
| Committed | Sum of `EN_ATTENTE` + `VALIDEE` commissions of a campaign. Remaining = budget − committed. |
| BudgetEpuise | Event: a campaign can no longer pay one more commission. |

## 4. Features

Error statuses used everywhere: **400** invalid body · **401** no/invalid token · **403** wrong role or
not owner · **404** unknown resource · **409** business rule refused · **429** rate limit.
Check order: see [architecture.md §4](architecture.md#4-cross-cutting-contracts).

### Module affiliate — participation

**F-01 Join a campaign** · `POST /api/v1/campaigns/{campaignId}/participations` · Bearer, PUBLISHER ·
R-01..R-05 · **201**
- Given Amine (ACTIVE) and "Crème solaire" (ACTIVE), when he joins, then 201 with a participation and a unique `affiliateLink`.
- Given Salma (ADVERTISER), when she joins, then 403.
- Given campaign id 999999, when Amine joins, then 404.
- Given Nora (PENDING), when she joins, then 409 "publisher not active".
- Given a PAUSED campaign, when Amine joins, then 409 "campaign not active".
- Given Amine already participates, when he joins again, then 409 "already participating".
- Given no token, then 401.

### Module affiliate — tracking

**F-02 Click & redirect** · `GET /r/{code}` · public · R-06..R-10, R-19, R-24 · **302**
- Given Amine's active link, when a visitor opens it, then 302 `Location: <landingUrl>?aff_click_id=<uuid>` and a click is stored (IP hashed).
- Given an unknown code, then 404 and no click stored.
- Given a deactivated participation or a non-ACTIVE campaign, then 404 and no click stored.
- Given an `ACTIVE` campaign whose end date has passed (or whose start date is in the future), then 404 and no click stored; the end date itself still redirects.
- Given a billable click from the same IP on the same link 2 minutes ago, then 302 with a new `aff_click_id`, click stored as non-billable.
- Given the last billable click was 15 minutes ago, then the click is billable.
- Given a CPC campaign and a billable click, then one `EN_ATTENTE` commission is created (F-04); a non-billable click creates none.

**F-03 Postback** · `POST /api/v1/postbacks` · Bearer, ADVERTISER · R-11..R-18 · **201** (new) / **200** (duplicate)
- Given a valid `clickId` of Salma's CPA campaign, when she posts `{clickId, orderId:"CMD-1001", type:"SALE"}`, then 201 with the conversion and its commission.
- Given CMD-1001 was already declared by Salma, when she resends it, then 200 with the existing conversion and nothing created.
- Given an unknown `clickId`, then 404.
- Given a `clickId` of Karim's campaign, then 403.
- Given a click older than 30 days, then 409.
- Given `type:"SIGNUP"` on a CPA campaign (or any postback on a CPC campaign), then 409.
- Given the campaign is not ACTIVE, then 409.
- Given a CPA_PERCENT campaign without `amount`, then 400.
- Given Amine (PUBLISHER) posts, then 403. Over the rate limit, then 429 (F-07).

### Module affiliate — commissions

**F-04 Commissions & budget** · no own endpoint (runs inside F-02 and F-03) · R-19..R-25
- Given "Crème solaire" (CPA_FIXED 50, budget 1000), when CMD-1001 is declared, then a 50 MAD `EN_ATTENTE` commission exists and remaining = 950.
- Given "Sérum éclat" (CPC 400, budget 1000), when 2 billable clicks occur, then 2 commissions and remaining = 200; `BudgetEpuise` is published once.
- Given 50 MAD remaining on "Crème solaire", when CMD-2001 and CMD-2002 arrive concurrently, then exactly one gets 201 and the other 409; committed = 1000 exactly.
- Given a CPC campaign with insufficient budget, when a billable click occurs, then 302, click stored, no commission.

**F-05 Validate / refuse a commission** · `PATCH /api/v1/commissions/{id}` · Bearer, ADVERTISER ·
R-26..R-29 · **200**
- Given Salma's `EN_ATTENTE` commission, when she sends `{decision:"VALIDER"}`, then 200 and status `VALIDEE`.
- Given `{decision:"REFUSER", motif:"commande annulée"}`, then 200, status `REFUSEE`, and the amount returns to the budget (900 → 950).
- Given `REFUSER` without motif, then 400. Given an unknown id, then 404.
- Given Amine (PUBLISHER), then 403. Given Karim (other advertiser), then 403.
- Given a commission already `VALIDEE` or `REFUSEE`, then 409.

**F-06 Dashboards** · Bearer · R-30..R-33 · **200**
- `GET /api/v1/dashboard/publisher?page&size` (PUBLISHER): one row per own participation.
- `GET /api/v1/dashboard/advertiser?page&size` (ADVERTISER): one row per own campaign.
- `GET /api/v1/dashboard/advertiser/campaigns/{campaignId}` (ADVERTISER): one campaign; 404 unknown, 403 not owner.
- `GET /api/v1/commissions?status&page&size` (PUBLISHER: own; ADVERTISER: own campaigns') — shows `motif`.
- Given scenarios 2.1, 2.2, 4.1, 5.1, 5.2 ran, when Amine opens his dashboard, then 3 clicks (1 non-billable), 2 conversions, 50 MAD validated, 0 pending; the refused commission is listed with its motif and excluded from earnings.
- Given the same data, when Salma opens hers, then 3 clicks (1 non-billable), 2 conversions, 50 MAD committed of 1000.
- Given Amine calls an advertiser dashboard route, then 403.

### Platform

**F-07 Postback rate limit** · applies to `POST /api/v1/postbacks` · R-34..R-36 · **429**
- Given a limit of 5/min, when Salma sends 5 postbacks (even duplicates) in a minute, then each is processed (200/201).
- When she sends a 6th in the same minute, then 429 ProblemDetail with `Retry-After` (seconds), not processed.
- Given Salma is limited, when Karim posts at the same time, then he is processed normally.
- Given one minute has passed, when Salma posts again, then it is processed.

**F-08 Cross-module synchronisation** · events, no endpoint · R-37..R-42
- Given "Sérum éclat" is exhausted, when `offer` receives `BudgetEpuise`, then the campaign becomes PAUSED and its participations are deactivated; its links return 404.
- Given Kenza suspends Salma, then Salma's ACTIVE campaigns become PAUSED, their participations are deactivated, links return 404.
- Given an advertiser pauses or ends a campaign via `PATCH /api/campaigns/{id}/status`, then its participations are deactivated.
- Given participations were deactivated, when Amine opens his dashboard, then past clicks, conversions and commissions are still shown.

### Foundations (enablers, no user-facing feature)

**F-00 Module & contracts** · R-41, R-43 · `affiliate` module skeleton, `V7` migration, `Clock` bean,
`OfferApi` extension (landing URL, advertiser id, campaigns by advertiser, enums exposed in
`offer.api`), `/r/**` public route, campaign status ownership fix.

## 5. Business rules

| ID | Rule | Features | Story |
|---|---|---|---|
| R-01 | Only `ROLE_PUBLISHER` may join a campaign (403). | F-01 | US1 |
| R-02 | The publisher must be `ACTIVE` (409). | F-01 | US1 |
| R-03 | The campaign must exist (404) and be `ACTIVE` (409). | F-01 | US1 |
| R-04 | At most one participation per (publisher, campaign) (409, DB unique constraint). | F-01 | US1 |
| R-05 | Publisher id always comes from the token; each participation gets a unique random 10-char base62 code. | F-01 | US1 |
| R-06 | `GET /r/{code}` is public and answers 302 to the offer landing URL with `aff_click_id=<clickId>` appended. | F-02 | US2 |
| R-07 | Unknown code, deactivated participation, non-`ACTIVE` campaign, or `ACTIVE` campaign outside its start/end dates (both inclusive, UTC day) → 404, nothing stored. | F-02, F-08 | US2 |
| R-08 | Every redirected click is stored with a random UUID `clickId`. | F-02 | US2 |
| R-09 | The IP is never stored or logged in clear: only HMAC-SHA256(ip, secret). | F-02 | US2 |
| R-10 | A click is billable unless a billable click exists for the same (ip hash, participation) in the last 10 minutes; non-billable clicks still redirect. | F-02 | US2 |
| R-11 | Only `ROLE_ADVERTISER` may post a conversion (403); advertiser id comes from the token. | F-03 | US3 |
| R-12 | If (advertiser, `orderId`) already exists → 200 with the existing conversion, nothing created. Checked before R-13..R-18. | F-03, F-04 | US3 |
| R-13 | Unknown `clickId` → 404. | F-03 | US3 |
| R-14 | A click of another advertiser's campaign → 403. | F-03 | US3 |
| R-15 | A click older than 30 days (`createdAt + 30d < now`) → 409. | F-03 | US3 |
| R-16 | Type must match the payout model: `SIGNUP`↔CPL, `SALE`↔CPA_FIXED/CPA_PERCENT; CPC accepts no postback → 409. | F-03 | US3 |
| R-17 | The click's campaign must be `ACTIVE` at postback time → else 409. | F-03, F-08 | US3 |
| R-18 | `CPA_PERCENT` requires `amount > 0` in the postback (400); ignored for other models. | F-03 | US3 |
| R-19 | CPC: each billable click creates one commission; non-billable clicks never do. | F-02, F-04 | US4 |
| R-20 | CPL/CPA: each new conversion creates exactly one commission. | F-03, F-04 | US4 |
| R-21 | Amount = `payoutValue`; CPA_PERCENT: `amount × payoutValue / 100`, scale 2, HALF_UP. | F-04 | US4 |
| R-22 | A commission is created `EN_ATTENTE`. | F-04 | US4 |
| R-23 | Committed (EN_ATTENTE + VALIDEE) never exceeds the campaign budget, including under concurrent requests. | F-04 | US4 |
| R-24 | Budget insufficient: postback → 409, nothing stored; CPC click → 302, click stored, no commission. | F-02, F-03, F-04 | US4 |
| R-25 | When remaining < `payoutValue` (fixed models) or = 0 (CPA_PERCENT), publish `BudgetEpuise(campaignId)` once per exhaustion. | F-04, F-08 | US4 |
| R-26 | Only `EN_ATTENTE` → `VALIDEE` or `REFUSEE`; any other transition → 409. | F-05 | US5 |
| R-27 | Refusing requires a non-blank `motif` (≤255) → else 400. | F-05 | US5 |
| R-28 | Only the campaign's advertiser decides: unknown 404, other role 403, other advertiser 403. | F-05 | US5 |
| R-29 | A refusal releases its amount to the campaign budget in the same transaction. | F-05 | US5 |
| R-30 | Publisher dashboard, per participation: clicks (total, billable, non-billable), conversions, earnings by status; `REFUSEE` excluded from earnings. | F-06 | US6 |
| R-31 | Advertiser dashboard, per campaign: same indicators + budget, committed, remaining. | F-06 | US6 |
| R-32 | Users see only their own data (403 on another's campaign or role route). | F-06 | US6 |
| R-33 | Lists are paginated: default size 20, max 100. | F-06 | US6 |
| R-34 | Each advertiser has a postback limit per minute set in config (`affiliate.postback.rate-limit.per-minute`). | F-07 | US7 |
| R-35 | Over the limit → 429 ProblemDetail + `Retry-After` (s), request not processed; every postback counts, duplicates included. | F-07 | US7 |
| R-36 | Limits are independent per advertiser. | F-07 | US7 |
| R-37 | On `BudgetEpuise`, `offer` sets the campaign `PAUSED` if it is `ACTIVE`. | F-08 | US8 |
| R-38 | A campaign becoming `PAUSED` or `ENDED` (any cause) deactivates all its participations. | F-08 | US8 |
| R-39 | `AdvertiserSuspended` pauses the advertiser's `ACTIVE` campaigns, which triggers R-38. | F-08 | US8 |
| R-40 | Deactivation never deletes clicks, conversions or commissions; they stay in dashboards. | F-08 | US8 |
| R-41 | Modules talk only through `*.api` packages and events (`ModularityTest`). | F-00, F-08 | FND |
| R-42 | A campaign going `PAUSED` → `ACTIVE` reactivates its participations. *(Proposed)* | F-08 | US8 |
| R-43 | Only the campaign's advertiser may change its status (`PATCH /api/campaigns/{id}/status`). *(Proposed — closes an existing gap)* | F-00 | FND |

## 6. Technical requirements

| ID | Requirement | How verified |
|---|---|---|
| T-01 | New module `affiliate` with `allowedDependencies = {"common", "profile :: api", "offer :: api"}`. | `ModularityTest` |
| T-02 | Schema only through Flyway (`V7__create_affiliate_tables.sql`, …); `ddl-auto: validate` stays. | App starts; integration tests |
| T-03 | All errors are RFC 7807 `ProblemDetail`, including 429. | Web slice tests assert `application/problem+json` |
| T-04 | Money is `BigDecimal` / `NUMERIC(12,2)`, MAD. | Code review; entity tests |
| T-05 | "Now" comes from an injected `Clock` in all new code; new timestamps are `Instant` / `TIMESTAMPTZ`. | Unit tests with `Clock.fixed` |
| T-06 | Budget concurrency is tested against PostgreSQL (Testcontainers), not H2. | `R-23` integration test |
| T-07 | Cross-module reactions use `@ApplicationModuleListener` (async, after commit, persisted in `event_publication`). | Modulith `Scenario` tests |
| T-08 | Secrets come from env: `JWT_SECRET`, `AFFILIATE_IP_HASH_SECRET`. | [operations.md](operations.md) |
| T-09 | Dashboards use a fixed number of aggregate queries per page (no N+1). | SQL log review in integration test |
| T-10 | Indexes back the billable lookup, `clickId` lookup and idempotence key. | Migration review |
| T-11 | No raw IP, token or secret in logs. | Code review |
| T-12 | Postman collection gets one folder per feature plus the end-to-end demo. | Collection run |

## 7. State machines

```mermaid
stateDiagram-v2
    [*] --> EN_ATTENTE: commission created (R-22)
    EN_ATTENTE --> VALIDEE: advertiser validates
    EN_ATTENTE --> REFUSEE: advertiser refuses + motif (releases budget)
    VALIDEE --> [*]
    REFUSEE --> [*]
```

Campaign (existing, in `offer`): `DRAFT → ACTIVE`, `ACTIVE ↔ PAUSED`, `ACTIVE|PAUSED → ENDED`.
Participation: `active=true` on join; `false` on campaign `PAUSED`/`ENDED`; back to `true` on reactivation (R-42).

## 8. Open questions

1. CPA_PERCENT needs an order amount the brief's postback doesn't carry — assumed optional `amount` (R-18).
2. Should a reactivated campaign reactivate its links? Assumed yes (R-42).
3. Several conversions per click (repeat purchases)? Assumed allowed, each with its own `orderId`.
4. Same `orderId` resent with a different `clickId`/`type`: assumed 200 with the original conversion (key = advertiser + orderId).
5. Who may pause a campaign — the owning advertiser only, or also admins? Assumed owner only (R-43).
6. Can a campaign's budget change after creation? Assumed no (no endpoint); the affiliate budget ledger copies it on first use.
7. A campaign past its `endDate` keeps status `ACTIVE` until someone changes it (no scheduler yet). US2 compensates by checking the dates on every click (D-28). Follow-up: a scheduled job in `offer` that moves expired campaigns to `ENDED` (which then deactivates links, R-38), and/or the redirect asking `offer` to end a campaign it finds expired.
8. Should publishers be warned before a campaign ends (e.g. one day before)? Idea: daily job in `offer` publishes a `CampaignEndingSoon` event (contract in `offer.api`, ADR-0002); `affiliate` listens and notifies the publishers of the campaign's active participations. Needs a notification channel, which the project does not have yet.
9. What should a visitor get when a link is no longer valid (ended/paused campaign)? Assumed 404 (R-07). Ad networks usually redirect to a fallback URL instead (unpaid, nothing recorded) and tell the publisher; a fallback redirect would replace the 404 for the inactive-campaign case only. Undecided.
