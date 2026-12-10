# Decision log

One line per decision; a full ADR only for real tradeoffs. `Accepted` = already in the code on
`main`; `Proposed` = planned for the affiliate sprint, confirm or change during review.
To change a decision, add a new line/ADR and mark the old one `Superseded`.

| ID | Decision | Why (one line) | Status |
|---|---|---|---|
| D-01 | Modular monolith with Spring Modulith, boundaries checked by `ModularityTest` | Module isolation without the cost of microservices | Accepted |
| D-02 | Stateless JWT access token (15 min) + DB refresh token (7 days) with rotation and replay detection | Revocable sessions while keeping requests stateless | Accepted |
| D-03 | `AuthenticatedUser` principal lives in `common.security` | Lets every module read the caller id without depending on `security` | Accepted |
| D-04 | Ownership violations throw Spring `AccessDeniedException` → 403 | Same 403 format as role checks, no custom exception | Accepted |
| D-05 | Flyway migrations + `ddl-auto: validate` | Schema reviewed as SQL; drift fails at startup | Accepted |
| D-06 | Errors as RFC 7807 `ProblemDetail` everywhere (MVC and filter chain) | One error shape for clients and tests | Accepted |
| D-07 | 400 = malformed input; 409 = valid input refused by a business rule | Clients can tell "fix your request" from "not allowed now" | Accepted |
| [ADR-0001](0001-budget-ledger-pessimistic-lock.md) | Budget ledger in `affiliate`, reserved under a pessimistic row lock | Guarantees R-23 under concurrent postbacks/clicks | Proposed |
| [ADR-0002](0002-event-contracts-in-offer-api.md) | Campaign event records and shared enums declared in `offer.api` | Avoids an `offer ↔ affiliate` cycle Modulith would reject | Proposed |
| [ADR-0003](0003-idempotent-postback.md) | Postback idempotence key = (advertiserId, orderId), checked first, backed by a unique constraint | Brands retry; retries must never create money twice | Proposed |
| [ADR-0004](0004-in-memory-postback-rate-limit.md) | In-memory Bucket4j bucket per advertiser, checked in a `HandlerInterceptor` | Simplest correct option for a single instance | Proposed |
| D-08 | New endpoints use `/api/v1/...` (brief); existing `/api/offres`, `/api/campaigns` unchanged | Follow the brief without breaking the existing API and Postman collection | Proposed |
| D-09 | Check order 401 → 403 role → 429 → 400 → (idempotence) → 404 → 403 owner → 409 | Deterministic, testable responses | Proposed |
| D-10 | Unknown campaign on join → 404 (not 409) | Consistent with the rest of the API | Proposed |
| D-11 | Redirect checks participation `active` **and** the campaign status, read from one `OfferApi.getCampaignById` call (the same call gives the landing URL) | Closes the async gap before F-08 events land; one lookup per click instead of two | Accepted |
| D-12 | One `Clock` bean (UTC); new timestamps are `Instant`/`TIMESTAMPTZ` | Testable 10-min/30-day windows; no timezone ambiguity | Proposed |
| D-13 | IP hashed with HMAC-SHA256 and secret `AFFILIATE_IP_HASH_SECRET` | A plain SHA-256 of an IPv4 is brute-forceable in seconds | Proposed |
| D-14 | Link code: 10 chars base62 from `SecureRandom`, unique constraint, retry on collision | Unguessable, short, URL-safe | Proposed |
| D-15 | Billable window measured from the last **billable** click (rolling 10 min) | Matches scenario 2.2 (2 min → no, 15 min → yes) | Proposed |
| D-16 | Concurrent clicks from the same IP within milliseconds may both be billable (no lock) | Rare; budget is still protected by ADR-0001 | Proposed |
| D-17 | Postback body has optional `amount`, required only for CPA_PERCENT | The brief's postback can't compute a percentage otherwise | Proposed |
| D-18 | "Archived" in the brief = existing `ENDED` status | No new campaign status needed | Proposed |
| D-19 | Budget "exhausted" = remaining < `payoutValue` (fixed) or = 0 (percent); event published once, flag reset when a refusal frees enough | Matches scenario 4.2 (200 MAD left < 400) | Proposed |
| D-20 | Several conversions per click allowed (distinct `orderId`) | Repeat purchases are legitimate | Proposed |
| D-21 | Commission decisions use optimistic locking (`@Version`) → 409 on concurrent decide | Two decisions on one commission can't both win | Proposed |
| D-22 | Brief's French names kept for statuses and events (`EN_ATTENTE`, `BudgetEpuise`, …) | Demo, Jira and code use the same words | Proposed |
| D-23 | Campaign reactivation (PAUSED → ACTIVE) reactivates participations via `CampagneReactivee` | Otherwise a resumed campaign has dead links | Proposed |
| D-24 | Only the owning advertiser may change a campaign's status | Today any authenticated user can (`anyRequest().authenticated()` + no owner check) | Proposed |
| D-25 | Budget ledger copies the campaign budget on first use | Campaign budgets can't be edited today; revisit if that changes | Proposed |
| D-26 | Rate limit counts every postback before validation, duplicates included | Matches scenario 7.1; protects the platform from any flood | Proposed |
| D-27 | `server.forward-headers-strategy: native`; client IP = `request.getRemoteAddr()` | Real visitor IP behind a proxy; lets Postman simulate visitors from localhost; only trusted (internal) proxies are honoured | Proposed |
| D-28 | The redirect also rejects an `ACTIVE` campaign outside its start/end dates (inclusive, UTC day of the `Clock`) → 404 | Nothing ends a campaign when its date passes yet, so a stale `ACTIVE` would keep redirecting; scheduled job and fallback redirect are open questions 7 and 9 | Accepted |
| D-29 | The redirect only follows `http`/`https` landing URLs; every redirect rejection uses the same 404 message and logs neither the link code nor the IP | Advertiser-typed URLs must not become `javascript:`/`file:` redirects; a visitor can't learn which case failed; no log injection | Accepted |
