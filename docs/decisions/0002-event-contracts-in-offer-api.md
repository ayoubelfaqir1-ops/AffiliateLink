# ADR-0002 — Campaign event contracts and shared enums live in `offer.api`

- **Status:** Proposed
- **Date:** 2026-12-08
- **Context:** Feature 8. `affiliate` calls `offer` synchronously (is the campaign active, payout,
  landing URL). In the other direction, `offer` must react when `affiliate` finds a budget exhausted
  (`BudgetEpuise`), and `affiliate` must react when `offer` pauses or ends a campaign.

## Problem

If `BudgetEpuise` is declared in `affiliate`, `offer`'s listener imports an `affiliate` type while
`affiliate` already depends on `offer::api`: a cycle. `ModularityTest` (`modules.verify()`) fails on
cycles. Separately, today's `offer.api.CampaignDto` exposes `offer.entity.enums.PayoutModel` and
`CampaignStatus`: any module using the DTO's fields would depend on `offer` internals, which
`allowedDependencies = "offer :: api"` forbids.

## Options considered

1. **Declare the events in `offer.api`** (the side that is depended on), including `BudgetEpuise`
   which `affiliate` publishes.
   + Dependency stays one-way (`affiliate → offer::api`). + No new module.
   − `offer.api` names an event that `offer` doesn't publish — must be documented.
2. **Declare all events in `common`.**
   + Trivially acyclic. − `common` slowly becomes a dumping ground of business concepts owned by nobody.
3. **Separate `events` module** depended on by both.
   + Clean ownership. − Extra module and package-info for three records; overkill here.

## Decision & safeguards

Option 1. In `ma.youcode.affiliatelink.offer.api`:

- Records `BudgetEpuise(Long campaignId)`, `CampagneMiseEnPause(Long campaignId)`,
  `CampagneTerminee(Long campaignId)`, `CampagneReactivee(Long campaignId)`.
- Move `PayoutModel` and `CampaignStatus` from `offer.entity.enums` to `offer.api` (pure move;
  entities and Flyway values unchanged).
- Extend `OfferApi` with what `affiliate` needs (landing URL, advertiser id, campaigns by
  advertiser) rather than letting `affiliate` read `offer` tables.

Safeguards:
- `affiliate/package-info.java`: `allowedDependencies = {"common", "profile :: api", "offer :: api"}`; `offer` stays `{"common", "profile :: api"}`.
- `ModularityTest` must stay green in every PR touching these packages.
- `CampaignService` publishes `CampagneMiseEnPause` / `CampagneTerminee` / `CampagneReactivee` on
  **every** status change path (manual PATCH, `AdvertiserSuspended`, `BudgetEpuise`) from one private method.
- Listeners are idempotent: re-delivery from `event_publication` must not fail or double-apply.
