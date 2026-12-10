# ADR-0003 — Idempotent postback keyed on (advertiserId, orderId)

- **Status:** Proposed
- **Date:** 2026-12-08
- **Context:** Feature 3. Brands' servers resend the same postback after timeouts or network cuts
  (scenario 3.2). Each new conversion creates a commission and consumes budget (feature 4).

## Problem

Without idempotence, a retried postback creates a second conversion and a second commission: the
publisher is paid twice and the budget drains for nothing. Checking "does it exist?" in Java only
is not enough: two retries arriving together both see "no" and both insert.

## Options considered

1. **Natural key (advertiserId, orderId)** with a DB unique constraint; lookup first.
   + Uses data the brand already has (its order number). + No client change.
   − A brand reusing an order number for a different sale gets the old answer (acceptable: order ids are unique per brand).
2. **`Idempotency-Key` header** stored per request.
   + Generic. − Brands must generate and keep a key; not in the brief; needs a TTL store.
3. **Key on clickId** (one conversion per click).
   + Simple. − Forbids repeat purchases from one click; a resend with another clickId is not caught.

## Decision & safeguards

Option 1.

- `UNIQUE (advertiser_id, order_id)` on `affiliate_conversions`.
- Order in `ConversionService.declare(advertiserId, request)`: (rate limit and validation already
  passed) → **existing (advertiserId, orderId)? return 200 with it** → 404 click → 403 owner →
  409 age / type / campaign → reserve budget → insert conversion + commission → 201.
- The duplicate check runs **before** ownership and window checks, so a retry always gets the same
  answer even if the click has since aged past 30 days.
- A concurrent duplicate that loses the race must not use "catch `DataIntegrityViolationException`":
  PostgreSQL aborts the whole transaction after a constraint violation, so the winner could no longer be
  re-read and (US4) the budget reservation would be lost. The insert is a native
  `INSERT ... ON CONFLICT (advertiser_id, order_id) DO NOTHING` (`ConversionRepository.insertIfAbsent`):
  1 row = created (201), 0 rows = a concurrent identical postback won → re-read it and answer 200.
  US4 must only create the commission / reserve budget when 1 row was inserted.
- A resend with the same `orderId` but different `clickId`/`type` returns the original conversion
  (logged at WARN); it is not treated as an error.
- Tests: duplicate → 200 and counts unchanged (R-12); concurrent duplicates on PostgreSQL → one row.
