# Starter onboarding preparation

Status: independently testable core and consumer proposal only. No production
onboarding route, retry worker, Collection HTTP adapter or migration is enabled.
PR #9 remains unmerged; this branch does not contain or modify reward settlement.
The core has no Spring bean annotation, so provisioning and current APIs cannot
accidentally invoke it. Tests use contract fakes, not Younes's service.

Collection coordination is tracked in [issue #10](https://github.com/ibelhaj-unipi/monster-tamers-hollow-parley/issues/10).

## Agreed behavior

Player owns identity, Charter and onboarding coordination. Collection alone owns
monster grants, Bonds and grant receipts. Provisioning creates only Player data.
The fixed starter set is Mossgrum, Quillwick and Glimmoth, each initially Bond 1.
Neither the public request nor the internal grant request accepts species choices.

`StarterOnboarding` separates starting a durable intent from retrying delivery.
An authenticated adapter must resolve `(iss,sub)` to the player's local UUID;
never pass a body/header player identity to `start`. A pending worker uses the
persisted grant ID and policy, including after a policy redeployment. Collection
timeouts leave the intent pending. Only a verified historical grant receipt can
complete it. Receipt verification requires exact player/grant/policy binding,
three distinct approved species, original Bond 1, receipt ID, Collection version
and commit timestamp. It does not inspect current collection Bonds, which may
have grown since onboarding. Receipt authenticity comes from the future secured
Collection adapter; object shape or a digest alone is not proof of origin.

## Proposed wire contract — needs Collection agreement

The public start shape follows PR #7: POST `/api/v1/players/me/onboarding`,
`Idempotency-Key`, strict body `{rulesVersion}`, 202 `{onboardingId,status}`.
Derive `NOT_STARTED` when no intent exists, `PENDING` without a verified receipt,
and `READY` only from the persisted completion. State GET is read-only.

Preserve the original PENDING acknowledgement on exact replay, even after READY;
poll state for progress. New keys for an existing intent return that same stable
acknowledgement when the rules version matches. A changed payload for a recorded
key or existing intent conflicts. Replay lookup precedes mutable Charter/policy
validation; authentication and basic input validation always run first.

Collection's proposed PUT `/internal/v1/players/{playerId}/starter-grant` already
appears in rulebook §8.3. Request: `{grantId,rulesVersion,starterPolicyDigest}`.
Expected 201/replay 200 with the same immutable original receipt. It must commit
the three grants and receipt atomically, deduplicate by **player forever**, and
never increase Bonds on replay, a new grant ID, HTTP key or policy redeployment.
Conflicting grant/policy identity should return 409 and no second grant.

Agree the receipt fields before writing an HTTP adapter: receiptId, playerId,
grantId, rulesVersion, starterPolicyDigest, three historical granted entries,
collectionVersion and committedAt. Collection must supply stable species IDs and
their mapping to the three approved names. The core enum is a domain name, not
an assumed catalogue ID or JSON encoding. Do not ship enum names as species IDs.
Agree policy-digest canonicalization and shared fixtures; no arbitrary digest
or UUID mapping has been selected here.

ADR #5 proposes Collection reading Player's onboarding record before granting.
The accompanying OpenAPI describes the proposed Player read route. It is not
implemented and is not available merely because it is documented. Collection
needs `onboarding:read`; Player needs `starter-grant:write`, using agreed
audiences/azp/client roles and HTTPS with exact host pins under ADR #6. The lookup
must verify the persisted player, grant ID, rules version, policy digest and
Charter/requested status at a configured Player origin. It must not trigger a
grant or synchronously call Collection back. That avoids a dependency cycle.

## Persistence and integration gate

Implement the Store port only after #9's base/migration sequence is settled.
Do not allocate V3 here: #9 owns it. A later migration should add an onboarding
table with player_id PK/FK, immutable unique grant_id, pinned rules/policy and
receipt fields, plus player-scoped HTTP replay records. Enforce unique receipt
identity and READY iff verified receipt metadata exists. Start and completion
must each use an atomic transaction with player-level serialization; completion
compares the expected immutable request and rejects replacement receipts.

Use migrator-owned functions with fixed search_path and PUBLIC EXECUTE revoked,
grant runtime only the required SELECT/EXECUTE privileges, and deny direct
receipt/READY rewrites. No cross-service database access. Verification belongs
in Player application code; the database enforces atomicity and immutability.
Never hold a database transaction open across network calls. A persisted PENDING
row is the recovery queue; a durable retry worker scans it with bounded backoff.
Lost remote acknowledgement or local completion failure retries the same grant.

Before enabling production: test the real migration, runtime permission denials,
concurrent starts/completions, restarts and crash recovery on PostgreSQL; test
real JWT signature/issuer/audience/azp/role/exp/iat/skew and public/internal route
separation; test strict JSON rejection of species/body player IDs and duplicate
fields; test HTTPS pins, timeouts, redirects, response-size limits and malformed
receipts against a mock server. Missing providers must fail closed, not activate
a production mock. Require authoritative provider contract tests before claiming
the cross-service exactly-once invariant is implemented.

## Reward compatibility

PR #9 head 2d214d8 contains main f1469a8. No source rebase is required at this
review. Gateway #7 keeps internal settlement routes private and does not alter
their payloads. Identity ADR #5 revision 2 conflicts with #9's distinct internal
audience, scopes and signed player_id approach: agree client roles, public azp,
mandatory timestamps/30-second skew and Encounter result lookup. Preserve
receipt-first replay during that change. TLS ADR #6 requires the shared pinned
client setup for #9's Collection receipt client. These are pending integration
changes, not evidence that reward amounts or receipt idempotency have regressed.
