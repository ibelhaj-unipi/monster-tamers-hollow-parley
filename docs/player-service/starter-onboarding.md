# Player starter onboarding

Player now stores and retries onboarding independently of Collection availability.
Provisioning creates no onboarding intent or collection entries. A Charter is
required before starting. State reports `NOT_STARTED`, `PENDING` or `READY`;
only a persisted, verified Collection receipt permits `READY`.

## Public API

`POST /api/v1/players/me/onboarding` requires HTTPS, a validated user token with
the configured web client `azp`, and `Idempotency-Key` (1–128 letters, digits,
`.`/`_`/`:`/`-`). The strict body is `{"rulesVersion":"v1.0"}`. Identity comes
from `(iss,sub)`. Species choices, player IDs, results, duplicate JSON fields
and scalar coercion are rejected.

The response is always the original `202 {onboardingId,status:"PENDING"}`.
The onboarding ID is also the internal grant ID. Same or different HTTP keys
reuse that one durable intent; changed rules conflict. Poll the existing state
GET for completion. Neither state GET nor profile provisioning grants monsters.

JWT signatures, issuer and public audience use the existing decoder. The shared
`RequiredJwtTimestampValidator` requires valid `exp` and `iat`, validates optional
`nbf`, and enforces a 30-second tolerance. The authentication converter also
requires nonblank `sub`. Onboarding routes enforce client identity and HTTPS.
Profile/Charter/state routes retain PR #9's public-token restrictions. Reward
routes retain its Encounter identity, operation scope, internal audience and
mandatory signed `player_id` checks. Timestamp validation runs once before route
authorization for both services. Reward settlement is merged into main; this
branch preserves its migrations V1–V3 and keeps onboarding in its separate
Flyway history.

## Collection consumer contract

The Collection implementation is unavailable. The following is the exact
Player consumer contract verified by HTTPS mocks; Younes must implement or agree
changes before real integration. No Collection code is included here.

Player calls `PUT /internal/v1/players/{playerId}/starter-grant` at a configured
HTTPS origin with its service bearer credential. Body:

```json
{"grantId":"<stable UUID>","rulesVersion":"v1.0","starterPolicyDigest":"74b5c2155886f520e9dd24b5ae1dba9681386d521d46425f961a0ebfc5d7c586"}
```

The digest is SHA-256 over these exact UTF-8 bytes, without a newline:

```text
["v1.0","Mossgrum","1","Quillwick","1","Glimmoth","1"]
```

Collection alone maps those three approved, case-sensitive names to its
catalogue IDs and creates the owned entries. No catalogue UUIDs are invented by
Player. One atomic Collection transaction must grant Mossgrum, Quillwick and
Glimmoth at Bond 1 and persist an immutable receipt, with permanent uniqueness
by player. Different grant IDs, HTTP keys or policy deployments must never
grant again or increase Bonds. Conflicting command identity returns 409.

First success is 201, replay 200, with this strict JSON shape:

```json
{
  "receiptId":"<UUID>","playerId":"<UUID>","grantId":"<UUID>",
  "rulesVersion":"v1.0",
  "starterPolicyDigest":"74b5c2155886f520e9dd24b5ae1dba9681386d521d46425f961a0ebfc5d7c586",
  "starters":[
    {"species":"Mossgrum","initialBond":1},
    {"species":"Quillwick","initialBond":1},
    {"species":"Glimmoth","initialBond":1}
  ],
  "collectionVersion":"<nonempty immutable grant version>",
  "committedAt":"<RFC3339 instant>"
}
```

Entry order does not matter. These are historical grant entries, not current
Bonds. Player verifies every identity/policy field, the exact three distinct
species, original Bond 1, receipt ID, version and parsed timestamp. A 2xx status
alone is insufficient. A digest is a policy identifier, not authentication.

For a fresh effect, Collection must verify the source through implemented
`GET /internal/v1/players/{playerId}/onboarding` on Player. It returns
`{playerId,grantId,rulesVersion,starterPolicyDigest,charterSelected:true,requested:true}`.
Collection compares all fields. It replays its own durable receipt before
calling Player, so dependency outages cannot break completed retries. Player's
GET is read-only and never calls Collection back.

Under identity ADR #5 revision 3, Collection validates Player's configured
`azp` and service-account `sub`, Collection public+internal audiences and
`collection:starter-grant:write`. Player's source GET requires Player
public+internal audiences, configured Collection `azp` and `sub`, and
`player:onboarding:read`. It exposes one named record, never a listing. No
signed `player_id` claim is required for this source read. Gateway must keep
all `/internal/**` routes private.

## Persistence and recovery

`db/onboarding/V1__starter_onboarding.sql` uses its own
`onboarding_schema_history` in the Player schema. The migration command runs
the existing Player ledger first, then this ledger, baselining only the new
ledger at zero. Existing Player migration checksums and PR #9's V3 are preserved.
No out-of-order migration or cross-service database access is needed.

The migrator owns tables and fixed-search-path security-definer functions;
PUBLIC execute is revoked. Runtime can read intents and call narrow
start/claim/defer/complete functions, but cannot insert, rewrite or delete the
ledger. Start serializes on the player's state row. Receipt completion is
atomic, uniquely binds the receipt ID, and cannot replace a committed receipt.
Standing, Rank and Charter are not mutated by onboarding.

A scheduled worker claims one due row with `SKIP LOCKED` and a 30-second lease,
then calls Collection outside a database transaction. Failures persist backoff
from 5 seconds up to 5 minutes. A crashed worker's lease expires. A lost remote
response or failed local completion reuses the same grant, relying on
Collection's durable semantic deduplication. Invalid receipts remain pending
for investigation/retry; no fabricated success or new grant ID is substituted.

## Configuration and verification

Set `PLAYER_ONBOARDING_COLLECTION_ORIGIN`,
`PLAYER_ONBOARDING_COLLECTION_TOKEN_FILE` and
`PLAYER_ONBOARDING_COLLECTION_CERTIFICATE` together. The certificate file must
contain exactly the pinned Collection leaf. Chain, hostname, exact-leaf and
validity checks remain enabled. Credentials reload from the file per request;
pin rotation requires restarting Player. Redirects are rejected, request/body
time is bounded to 10 seconds and receipts to 64 KiB. Missing provider
configuration leaves attempts pending. An invalid configured origin/pin fails
startup. Token/certificate files must be mounted read-only and never committed.

Configure `PLAYER_ONBOARDING_COLLECTION_SUBJECT` for source reads; the default
client ID is `collection-service`, internal audience `player-service-internal`
and web client `hollow-parley-web`, each overridable with the corresponding
`PLAYER_ONBOARDING_*` setting. Shared-stack service TLS, JWKS trust and secret
mounts still belong to the platform TLS/identity milestone; base Compose is
unchanged. Controlled component tests run real HTTPS and PostgreSQL.

Run Maven `clean verify spotbugs:check`. The opt-in component command adds
`-Dplayer.onboarding.live=true -Dplayer.live=true -Dplayer.reward.live=true` and an optional
`-Dplayer.newman=/path/to/newman`. It executes the onboarding Postman collection
and the existing registration and reward suites. It verifies pending outage,
authenticated source lookup, successful receipt completion and restart replay
while Collection is unavailable. Database tests cover concurrent starts,
claims/completion, expired leases, lost local completion and runtime privileges.

## Main reconciliation verified 2026-11-12

Main's reward merge `5e9ced3` is an additive parent of this branch. Both APIs use
the shared timestamp validator; Collection source reads also have signed-JWT
regressions for missing/malformed claims, out-of-tolerance tokens and permitted
clock skew. The restored `internalServiceJwt` scheme is checked by CI's
security-scheme reference validation as well as OpenAPI 3.1 validation.

Local `clean verify spotbugs:check` passed: 107 tests, zero failures/errors,
three opt-in skips and zero SpotBugs findings. All three opt-in HTTPS/PostgreSQL
suites passed together, including reward Postman settlement and onboarding
outage/restart replay. Five Python checks and Compose validation passed.
Migrations V1–V3 and reward operations/receipt schemas are unchanged; both
installation orders remain covered. These results use controlled Collection
providers and do not establish readiness of PR #13.
