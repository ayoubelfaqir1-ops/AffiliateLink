# ADR-0001 — Budget ledger in `affiliate`, reserved under a pessimistic lock

- **Status:** Proposed
- **Date:** 2026-12-08
- **Context:** Feature 4. A campaign's budget is defined in `offer` (`offer_campaigns.budget`), but
  commissions are created in `affiliate`, from two entry points: CPC billable clicks (F-02) and
  postbacks (F-03). Scenario 4.3 sends two postbacks at the same moment with budget for only one.

## Problem

"Read remaining budget, then insert commission" is a check-then-act race: two transactions both read
50 MAD remaining, both insert 50 MAD, the campaign ends at 1 050 / 1 000. Summing commissions on every
request has the same race and gets slower as the table grows. Calling `offer` to "decrement budget"
would put money logic in two modules and make the call cross a module boundary inside a hot path.

## Options considered

1. **Pessimistic row lock on a ledger row** (`affiliate_campaign_budgets`, one row per campaign,
   `SELECT … FOR UPDATE` via `@Lock(PESSIMISTIC_WRITE)`).
   + Simple, correct, PostgreSQL does the queueing. + Losers get a clean 409 after waiting.
   − Serialises writes **per campaign** (fine at this scale). − Must keep transactions short.
2. **Optimistic locking** (`@Version` on the ledger, retry on conflict).
   + No blocking. − Under contention callers retry or fail with 409 even when budget remains;
   retry loops add code and nondeterminism to scenario 4.3.
3. **Conditional update**: `UPDATE … SET committed = committed + :a WHERE campaign_id = :id AND committed + :a <= total_budget`, check rows affected.
   + Atomic, no explicit lock. − Logic hidden in SQL; exhaustion detection and event publishing
   need a second read; harder to read for the team.

## Decision & safeguards

Option 1. `BudgetService.reserve(campaignId, amount)` and `release(campaignId, amount)` are the only
writers of `committed`, always called **inside** the caller's transaction (postback, CPC click,
refusal), so the commission row and the ledger row commit or roll back together.

- Ledger row created on first use with `INSERT … ON CONFLICT (campaign_id) DO NOTHING`, copying the
  budget from `OfferApi` — avoids a duplicate-insert race between two first requests.
- Lock order is always: ledger row first, then commission rows — no deadlock between reserve and release.
- `reserve` refuses when `committed + amount > total_budget` (409 / no CPC commission).
- Exhaustion (`D-19`) is detected under the same lock; `BudgetEpuise` is published once (flag).
- Invariant `committed = Σ EN_ATTENTE + VALIDEE` is asserted by an integration test.
- Concurrency is tested on PostgreSQL via Testcontainers with two threads and a `CountDownLatch`
  (H2's locking differs; T-06).
- No remote or event call happens while the lock is held.
