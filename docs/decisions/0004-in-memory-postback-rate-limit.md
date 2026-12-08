# ADR-0004 — Per-advertiser postback rate limit, in memory with Bucket4j

- **Status:** Proposed
- **Date:** 2026-12-08
- **Context:** Feature 7. One brand must not be able to flood `POST /api/v1/postbacks` and slow the
  platform for others. Limit per advertiser per minute, from configuration; 429 + `Retry-After`.

## Problem

Without a limit, a buggy brand integration retrying in a loop takes DB locks (ADR-0001) and
connections from everyone. The limit must be per advertiser (scenario 7.1: Karim is not affected
when Salma is limited) and must reject **before** any processing.

## Options considered

1. **Bucket4j in memory** (`ConcurrentHashMap<advertiserId, Bucket>`), interval refill of N tokens per minute.
   + Tiny dependency, thread-safe, gives the wait time for `Retry-After`. + No infrastructure.
   − Per JVM: with 2 instances each advertiser gets 2× the limit. − Lost on restart (harmless).
2. **Hand-written fixed-window counter.**
   + No dependency. − Easy to get wrong (window edges, races); reinvents option 1.
3. **Redis-backed limiter** (Bucket4j + Redis, or gateway-level).
   + Correct across instances. − Adds Redis to dev, tests and deployment for a single-instance app.

## Decision & safeguards

Option 1, implemented as a `HandlerInterceptor` registered for `/api/v1/postbacks` only. It runs
after Spring Security, so the advertiser id is read from `AuthenticatedUser` (no token parsing twice).

- Config: `affiliate.postback.rate-limit.per-minute` (default 60; the demo profile uses 5).
- Refill: `refillIntervally(N, 1 minute)` → exact "N per minute" behaviour of scenario 7.1.
- Over the limit: throw `RateLimitExceededException(retryAfterSeconds)`; `GlobalExceptionHandler`
  returns 429 `ProblemDetail` with header `Retry-After` (rounded up to whole seconds).
- Every postback consumes a token, before validation, duplicates included (D-26).
- Tests: unit test with a manual Bucket4j `TimeMeter` (no sleeping); web test for 429 + header +
  ProblemDetail; independence test with two advertisers.
- **Revisit before running more than one instance** — move buckets to Redis (option 3); noted in
  [operations.md](../operations.md).
