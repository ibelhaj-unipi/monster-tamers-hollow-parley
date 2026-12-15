# Collection review and integration readiness

Reviewed Collection PR #13 at `3191c5b` against Player #12 at `358ee40` and
Hollow Parley v1. Main remains `f1469a8`. All other open PR heads are unchanged;
their previous decisions were inspected without duplicate reviews. GitHub
REQUEST CHANGES was submitted on #13, review `5872389382`.

## Collection findings

The Spring controller/service/repository separation is clear. The migration
command separates migrator and runtime accounts; runtime cannot change species
or schema. The Dockerfile pins both images and runs as UID/GID 10001. All ten
species names, Force/Cunning/Empathy values and rarities match the approved table.
Images use an allow-listed classpath location, reject traversal and set nosniff.

Blocking issues in the submitted foundation:

- **Authorization bypass:** CollectionController's class prefix `/api/v1` turns
  its internal routes into `/api/v1/internal/...`; the security filter protects
  `/internal/**` instead. A signed ordinary user token without scopes, service
  identity or player_id can grant any catalogue species to another player and
  read another player's team. Both requests also succeed without HTTPS.
- **Ownership and Bond:** the schema lacks unique `(player_id,species_id)` and
  only checks Bond >= 0. The grant method writes Bond 0. Different source
  references duplicate a species; runtime can set Bond 99. A changed species
  with the same source reference returns the old monster instead of a conflict.
- **Teams:** active routes use monster-instance IDs, reject an empty draft and
  omit expected team/rules versions and validity codes. Database constraints
  permit foreign-player team members and positions beyond three. One-team-per-
  player, member identity/position uniqueness and service-level selection owner
  checks do exist. Ordinary team replacement succeeded in the probe; no
  replacement failure is claimed.
- **Catalogue completeness:** habitat and trait/axis data are absent even though
  the approved specification defines them. Species/content version fields are
  also missing. The seed's claim that those rules are unconfirmed is stale.
- **Wire contract:** the OpenAPI documents three catalogue operations but omits
  active collection/team/grant/snapshot routes. It uses page/size, name ordering,
  flattened species attributes and ProblemDetail errors rather than the shared
  cursor/speciesId/schema/error contracts. Public paths differ from Gateway.
  Public reads require a player_id token claim without an agreed mapping
  mechanism; tokens without exp/iat are accepted by the current validator.
- **Verification:** the submitted 15-test suite has one failure at
  CollectionRepositoryConstraintTests:155. JPA merges the existing composite ID
  instead of inserting a duplicate; use a real duplicate INSERT to test that
  constraint. Hosted green run 43110692707 checks only Player, not Collection.

The generic effect/team routes should either be removed from this catalogue
foundation or secured and brought into the approved model before merge. Missing
starter delivery is a later integration dependency, not a claim that a catalogue
foundation must implement every future Collection feature.

## Starter compatibility

| Requirement | Collection #13 | Player integration consequence |
|---|---|---|
| Fixed three starters atomically | Missing; generic POST grants one selected species | Cannot use it for onboarding |
| Permanent per-player idempotency | Missing; only non-null player/source-reference uniqueness | New references create repeated species |
| Authenticated internal allocation | Incompatible path matcher and generic scope; no caller/audience separation | Player's intended scope is not a usable provider contract |
| Player identity verification | Missing on effects; target UUID is trusted from path | No Player source verification or Charter/request prerequisite |
| Immutable grant receipt | Missing; response is mutable MonsterView | A 200 response cannot establish READY |
| Authenticated receipt lookup | Missing | PUT replay can serve recovery once implemented; no GET exists today |
| Network-failure recovery | No durable grant operation/receipt | Existing source-reference lookup is not starter recovery |
| Ownership and initial Bond | Incompatible instances and Bond 0 | Must become unique species ownership and initial Bond 1 |

`PUT /internal/v1/players/{playerId}/starter-grant` appears only in the Player
consumer proposal, not Collection controllers or its OpenAPI. The existing
generic route is not an alternative implementation of that contract. Collection
also lacks the authenticated capture-receipt endpoint needed by reward #9.

## Exact provider work for Younes

Implement the consumer contract in
`docs/api/collection-starter-consumer.openapi.yaml`, or agree a revision before
either side changes production integration:

1. Require HTTPS, Collection public + distinct internal audiences, configured
   Player `azp` and service-account `sub`, valid timestamps, and
   `collection:starter-grant:write`. Ordinary user tokens cannot grant.
2. Accept only `{grantId,rulesVersion,starterPolicyDigest}` on the canonical PUT.
   Use the stable grant ID and pinned policy from Player; never accept species,
   Bonds or allocation results from this request.
3. Before a fresh effect, authenticate a GET to Player's implemented
   `/internal/v1/players/{playerId}/onboarding`. Match player, grant, rules and
   policy and require `requested` and `charterSelected`. Collection presents
   Player public/internal audiences, its configured azp/sub and
   `player:onboarding:read`. Missing context means no grant; outages stay retryable.
4. In one local transaction, serialize by player, enforce permanent player grant
   uniqueness, create Mossgrum/Quillwick/Glimmoth at Bond 1 and commit the receipt.
   Enforce unique player/species and Bond 1..5 independently. Do not increase
   Bonds on replay, new HTTP keys, changed grant IDs or redeployment.
5. Return 201 initially and 200 with the immutable original receipt on replay.
   The strict fields are receiptId, playerId, grantId, rulesVersion,
   starterPolicyDigest, starters, collectionVersion and committedAt. Starters
   contain three distinct `{species,initialBond:1}` entries with the approved
   names. These are historical grants, not current Bonds. The policy digest
   vector is specified in the consumer contract and starter-onboarding guide.
6. Replay a durable exact receipt before source/policy calls. Conflicting
   command identity returns 409 with no second effect; unreachable dependencies
   return retryable 503. Retries after lost acknowledgements use the same PUT.
   A separate authenticated GET receipt endpoint may be agreed for operations,
   but Player does not require or assume one today.

For public Collection reads, obtain the canonical UUID from Player's existing
authenticated `GET /api/v1/players/me/state` using the relayed user JWT, or agree
another protected mapping contract. That read is side-effect free. Do not query
Player's database, cast sub into a UUID or assume Keycloak already supplies the
claim. This is separate from the service-token source lookup for starter grants.

## Player dependencies and local preparation

#12 contains the necessary #11 semantics through production Onboarding classes,
PostgreSQL state and transport tests: stable per-player intent, pinned policy,
replay, pending outage recovery, receipt verification and immutable completion.
It does not include #11's unused StarterOnboarding class or fake Store. Merging
#11 as well would introduce a parallel unused model and stale role-based source
lookup documentation. Treat it as superseded; it was not closed or modified.

#12's reconciliation commit has parents `e8b1f7f` and reward head `2d214d8`.
Its base is #9's branch, and its security dispatcher preserves both caller
contracts and reward's signed player_id requirement. Reward source and V3 are
unchanged. Onboarding uses its own Flyway ledger. Both installation orders are
covered, including preserving completed onboarding when reward V3 is applied.

Local branch `test/player-collection-readiness`, based on verified #12, adds
three HTTPS/PostgreSQL consumer regressions. Missing canonical endpoint,
incompatible-scope 403 and a legacy 200 single-monster body all leave Player
PENDING with the same grant ID and no receipt. The client sends no species
choice and never falls back to `/api/v1/internal/**` or downgrades credentials.
No production contract or teammate branch is changed. Keep Player's existing
strict verifier; configure origin, pinned certificate, rotating credential file
and Collection caller subject only after the provider contract is approved.

## Verification scope and next order

Collection's unchanged suite: 15 tests, one failure, zero errors. Its migration
tests passed. Separately run SpotBugs: zero findings. Six diagnostic tests in an
isolated source copy reproduce the unsafe behavior using real signed JWTs,
production security and PostgreSQL; diagnostic success is not security approval.
All three OpenAPI documents parse as 3.1. Compose and five Python checks pass,
but base Compose contains only Player; no Collection deployment or TLS listener
is configured or claimed tested. The SVG assets were inspected for external
scripts/links. No private keys or credentials were added to Git.

Player's local `clean verify spotbugs:check` completed with **96 tests, zero
failures/errors, three opt-in skips and zero SpotBugs findings**. All three
new consumer regressions passed against pinned HTTPS and PostgreSQL. Collection
was run with `sh ./mvnw` because its submitted wrapper lacks the executable bit.
Its standalone SpotBugs run does not change the failing test verdict.
The three enabled Player HTTPS component suites also passed together with zero
failures/errors/skips: registration 9 requests, rewards 18 requests/27 assertions,
and onboarding 22 requests including unavailable-provider restart replay. These
use controlled providers and do not establish compatibility with Collection #13.

Safe proposed order, requiring later authorization for every PR action:

- Fix/review #13's security, model and failing tests; a corrected catalogue-only
  foundation can land independently of Player onboarding.
- Merge #9 before refreshing #12 from current main and retargeting it. Do not
  merge #11 alongside the replacement implementation.
- Agree the provider contract, then review a Collection starter-grant increment
  against Player's source lookup. Resolve identity ADR Q7 separately for rewards.
- Add shared TLS/JWKS/credential configuration and run real-service grant,
  lost-response, concurrency and restart tests before enabling integration.

No PR was merged, closed, retargeted or rewritten, and no code was published.
