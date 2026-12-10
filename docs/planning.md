# Sprint plan — Module affiliate (Jira)

Plan for the brief "le module affiliate" (8 features, days 2–6). Rules and acceptance criteria are
**not** copied here: each story links to its feature in [spec.md](spec.md). Archive this file when
the sprint is done; spec, architecture and decisions stay.

## 1. Jira setup

| Item | Convention |
|---|---|
| Project key | `AF` |
| Issue types | Epic → Story (= one `F-xx`) → Sub-task |
| Board columns | To Do → In Progress → In Review (PR open) → Done |
| Priority | **Must** = in the brief's acceptance criteria · **Should** = needed for a correct/secure product (Proposed rules) · **Could** = polish |
| Story summary | `US<n> · <feature name>` (brief numbering) — Jira key `AF-xx` stays the unique id |
| Branch | as given by the brief, e.g. `feature/US3-postback`; foundations: `feature/FND-affiliate-module` |
| Commit | Conventional Commits with ids: `feat(affiliate): F-03 idempotent postback (R-12)` · `test(affiliate): R-23 concurrent budget reservation` · `docs: decisions D-17` |
| PR title | `US3 · Déclaration par postback (AF-xx)` — PR description lists the R-xx covered |

### Story template (paste into the Jira description)

```
En tant que <acteur>, je veux <objectif> afin de <valeur>.

Critères d'acceptation : voir docs/spec.md → F-0x (Given/When/Then, statuts d'erreur inclus)
Règles : R-xx, R-yy (docs/spec.md §5)
Branche : feature/USx-...
Responsable : <nom>      Estimation : <h>
```

## 2. Definition of Ready (a story may start when…)

- Its F-xx exists in spec.md with every error status written as Given/When/Then.
- Its R-xx are in the rules table; any `Proposed` decision it relies on is in the decisions log.
- Dependencies (table below) are Done, or the blocking part is stubbed behind the API interface.
- Seed data for its scenarios exists in [testing.md](testing.md#2-seed-dataset).

## 3. Definition of Done

- [ ] Every acceptance criterion of the F-xx passes.
- [ ] Each R-xx has at least one test whose `@DisplayName` starts with `R-xx:` (see testing.md).
- [ ] `./mvnw test` green, including `ModularityTest`.
- [ ] Flyway migration added (never edit a merged `V*` file).
- [ ] Postman folder for the feature updated and run.
- [ ] spec.md / decisions updated if behaviour or a decision changed (`Proposed` → `Accepted`).
- [ ] PR reviewed and merged to `main`; Jira story moved to Done with the PR link.

## 4. Standard sub-tasks (one endpoint at a time)

`STD-1` DTOs + mapper → `STD-2` migration + entity + repository → `STD-3` service (rules, transaction)
→ `STD-4` controller + security rule → `STD-5` unit + web slice tests (`R-xx:` names) →
`STD-6` integration test if DB/locking/events involved → `STD-7` Postman → `STD-8` docs + commit.
Skip the ones that don't apply (F-04 has no controller; F-08 has no endpoint).

## 5. Epics & stories

**Epic AF-E1 · Foundations (affiliate)** — must be merged first.

| Story | F / R | Prio | Est (h) | Depends on | Content |
|---|---|---|---|---|---|
| FND · Module affiliate & contracts (day 1) | F-00 · R-41, R-43 | Must | 5 | — | `affiliate` package + `package-info` (T-01); `V7` migration (all affiliate tables); `Clock` bean; move `PayoutModel`/`CampaignStatus` to `offer.api`; extend `OfferApi` (landingUrl, advertiserId, campaigns by advertiser); event records in `offer.api`; permit `/r/**`; owner check on campaign status PATCH (R-43); `.env` key `AFFILIATE_IP_HASH_SECRET` |

**Epic AF-E2 · Module affiliate**

| Story | Day | F / R | Prio | Est (h) | Depends on |
|---|---|---|---|---|---|
| US1 · Rejoindre une campagne | 2 | F-01 · R-01..R-05 | Must | 4 | FND |
| US2 · Clic et redirection | 3 | F-02 · R-06..R-10 | Must | 6 | US1 |
| US3 · Déclaration par postback | 4 | F-03 · R-11..R-18 | Must (R-17, R-18 Should) | 6 | US2 |
| US4 · Commissions et budget | 5 | F-04 · R-19..R-25 | Must | 7 | US3 (CPC part: US2) |
| US5 · Validation des commissions | 5 | F-05 · R-26..R-29 | Must | 4 | US4 |
| US6 · Tableaux de bord | 6 | F-06 · R-30..R-33 | Must | 6 | US5 |
| US7 · Limitation du débit du postback | 6 | F-07 · R-34..R-36 | Must | 3 | US3 |
| US8 · Synchronisation entre modules | 6 | F-08 · R-37..R-42 | Must (R-42 Should) | 5 | US4, FND |
| DEMO · Parcours de bout en bout | 6 | S-01..S-07 | Must | 2 | US1–US6 |

Total ≈ 48 h. Day 6 is the overloaded day (US6 + US7 + US8 + demo ≈ 16 h): start US7 on day 4
right after US3 if time allows — it only depends on the postback endpoint existing.

### Per-story sub-task notes (only what is non-obvious)

- **US2:** HMAC helper + test that no clear IP reaches DB or logs (R-09); redirect reads the campaign once with
  `OfferApi.getCampaignById` (D-11); append `aff_click_id` with `UriComponentsBuilder` (landing URL may already have a query string).
- **US3:** idempotence first (ADR-0003); race handled with `INSERT ... ON CONFLICT DO NOTHING` → 200 (not a caught exception: PostgreSQL aborts the transaction).
- **US4:** `BudgetService` + PostgreSQL concurrency test (ADR-0001, T-06); wire CPC into the click path.
- **US5:** `@Version` on commission → 409 on concurrent decisions (D-21); release under the ledger lock.
- **US6:** grouped aggregate queries per page, assert query count (T-09).
- **US7:** interceptor + `Retry-After` + ProblemDetail 429 (ADR-0004).
- **US8:** one private publish method in `CampaignService` for all status paths; listener tests with Modulith `Scenario`.

## 6. Importing into Jira

[jira-import.csv](jira-import.csv) holds the two epics and ten stories (Summary, Issue Type,
Epic Name/Link, Priority, Original Estimate in seconds, Labels, Description). Import it with Jira's
CSV importer (needs Jira admin rights; map *Epic Link* to the parent field), or create the issues
through the Atlassian connector. Jira priority used: Highest = Must (all stories are Must; Should-level rules are sub-items inside them).
