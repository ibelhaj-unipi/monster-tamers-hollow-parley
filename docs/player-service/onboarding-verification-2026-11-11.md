# Starter onboarding verification — 2026-11-11

Local branch: `feat/player-starter-onboarding`, based on verified main
`f1469a837d85cda6d82eb22d77410832993ce2d7`. PR #4 is merged; #9 remains open at
`2d214d8`. Existing preparation, reward and frontend worktrees were clean and
preserved. No code was pushed or published and no PR was merged.

## PR review

All six open PRs were inspected before development. New #8 head `7afad5d`
addresses normalized-path confinement and adds stacked-PR frontend CI;
47 tests, type-check, lint, build and generated API drift checks passed locally.
Hosted frontend CI passed. GitHub approval submitted, review 5865204774.

TLS ADR #6 revision 3 `1da9f7d` addresses pinned-anchor validity and running-stack
rotation/restart. Design approval submitted, review 5865205652; real per-client
TLS matrix remains implementation work. Identity ADR #5 revision 3 `4dc00b8`
aligns audiences/scopes and receipt-first replay with #9. Comment submitted,
review 5865206559, retaining Q7: #9's mandatory signed `player_id` is not supplied
by ordinary Keycloak client-credentials tokens. No security check was removed.

#7 and #9 are unchanged and received no duplicate review. #9's fresh Maven and
SpotBugs run passed: 57 tests, zero failures/errors, two opt-in skips, zero
findings. #11's preparation core was reviewed as author and received a comment,
review 5865208584; its fresh 35-test/SpotBugs run passed with one skip and zero
findings. Hosted Player Actions passed for #5/#6/#7/#9/#11.

## Implemented scope

The onboarding package adds durable start/claim/defer/complete operations,
authenticated public start and Collection-only source lookup, strict receipt
validation, pinned HTTPS Collection transport and a scheduled retry worker.
State now reports onboarding status and its pinned rules version. Provisioning
still creates only Player data; onboarding does not mutate Charter, Standing or
Rank and does not create Collection tables or records.

The onboarding Flyway ledger is independent of the existing main ledger and
does not allocate or edit reward V3. Both the production migration command and
Spring migration strategy run the two ledgers. Runtime cannot directly rewrite
the onboarding ledger; receipt uniqueness and completion are atomic.

## Executed checks

- `clean verify spotbugs:check`: **59 tests, zero failures/errors, two opt-in
  skips; zero SpotBugs findings**. Includes real PostgreSQL migration,
  concurrency, lease recovery, outage/backoff, lost local completion, receipt
  replacement/identity and runtime privilege tests.
- Authentication tests cover issuer/audience/signature validation, caller and
  scope separation, mandatory timestamps, 29/31-second expiry cases, future
  timestamps, plaintext denial, identity derivation and sanitized retry errors.
- Transport tests cover exact certificate pinning, hostname/validity failures,
  redirects, malformed/oversized/coerced receipts, credential refresh/failure and
  a stalled response body. Verification was not disabled.
- Both opt-in live tests passed separately from the default skips. Registration
  executes its original **9 requests/14 assertions**. Onboarding executes
  **16 Pending + 3 Ready + 3 Ready-after-restart requests**, against actual
  HTTPS Spring, signed JWKS, pinned Collection mocks and PostgreSQL. The fixture
  verifies a real authenticated source callback and one simulated grant effect.
- Five Compose configuration tests passed; Compose config validation, both
  OpenAPI 3.1 contracts, Postman JSON and Git whitespace checks passed.

## Reward compatibility experiment

A disposable detached checkout combined reward head `2d214d8` with the local
onboarding code. Only that scratch checkout combined security route dispatch;
the real reward branch was not edited. The migration-version expectation was
adapted from main V2 to reward V3. **92 tests passed, zero failures/errors, three
opt-in skips.** A scratch-only test also applies onboarding after main V2,
completes a receipt, then applies reward V3 and verifies receipt preservation.
The normal combined tests exercise reward-first migration order as well.
The opt-in reward component test also passed in that combined checkout:
**18 HTTPS requests, 27 assertions, zero failures**, including persisted
Standing/receipt checks after restart.

This is compatibility evidence, not a merge. SecurityConfiguration and the
Player OpenAPI document still need a deliberate integration when #9 lands.
Collection's implementation and shared Keycloak/TLS deployment remain external;
the exact mock-verified consumer contract is documented in
`starter-onboarding.md` and `../api/collection-starter-consumer.openapi.yaml`.
