# Collection Service integration requests

These requests identify work owned by Player, Gateway, platform configuration, or CI. No files outside the Collection Service, its docs, and its own Compose entries are changed.

## Player Service owner

1. Call `PUT /internal/v1/players/{playerId}/starter-grant` after Player has persisted a READY onboarding intent. Use the exact contract in `docs/api/collection-starter-consumer.openapi.yaml` from commit `0d77a3f`, including Player azp/sub, both Collection audiences, `collection:starter-grant:write`, HTTPS, and the fixed grant ID/rules/policy fields. The starter route is internal-only; do not invoke it from Vue or forward a player's token to it.
2. Public Collection routes resolve canonical player identity by forwarding the authenticated user JWT to Player `POST /api/v1/players/me`. Ensure user tokens used for Collection also have the Player audience, and preserve TLS verification for the configured `COLLECTION_PLAYER_PROFILE_URI`.

## Identity platform / deployment owner

Configure `COLLECTION_OIDC_INTERNAL_AUDIENCE`, `COLLECTION_STARTER_CALLER_AZP`, and `COLLECTION_STARTER_CALLER_SUB` to the exact Player service client identity. Configure the Collection client-credentials token endpoint, `COLLECTION_PLAYER_CLIENT_ID`, and `COLLECTION_PLAYER_CLIENT_SECRET`; the issued token must contain Player's public and internal audiences, the configured Collection azp/service-account sub, and `player:onboarding:read`. Install the Player and identity-provider issuing certificates into the Collection runtime trust store. Keep the client secret in a deployment secret, not a committed environment file.

## Gateway / frontend owner

Forward authenticated HTTPS requests for `/api/v1/collection` and `/api/v1/collection/{monsterId}` to Collection, preserving the shared `{code,message,retryable,correlationId}` body and validating the Collection certificate. Never expose `/internal/v1/**` through the Gateway. The frontend may call Player onboarding, but Player must trigger the starter grant after it verifies READY.

## CI / repository maintainer

Run the Collection unit/controller tests, PostgreSQL Testcontainers suite, SpotBugs, dependency analysis, and image vulnerability checks in CI. The workflow is outside the Collection change scope.

The Player Maven wrapper download failure reported separately is also owned by the Player/CI maintainers. The reported log omitted the HTTP status; capture that status before changing the wrapper distribution URL.
# Encounter Service owner: confirm the immutable team snapshot consumer contract

Collection now exposes the owner's saved ordered team at `GET/PUT /api/v1/team` and persists
team version, rules version, validity and validation codes. Before Encounter integration, please
confirm the internal HTTPS route, audience/client identity, scope, and snapshot schema expected
for (ordered species ids, species definitions/traits, bonds, team version and rules version).
Collection will expose a dedicated internal read-only snapshot after that contract is agreed;
ordinary player JWTs must not access it. Owner: Encounter Service teammate.

## Encounter and Player owners: approve ordered capture settlement contract

Collection cannot safely implement durable capture effects until the Encounter command and
Player receipt consumer agree on the same immutable receipt. The current proposed source is
`docs/gameplay/hollow-parley-rules-v1-proposed.md` §§7.1–7.4 and 8.1–8.3, with the digest
canonicalization/test vector in `docs/player-service/reward-settlement.md`.

Please approve or provide a coordinated replacement for these exact points:

1. Encounter sends `PUT /internal/v1/encounter-captures/{encounterId}` with exactly
   `{playerId,encounterId,resultSeq,resultDigest,rulesVersion,policyDigest,outcome,tier,speciesId}`.
   The result sequence is a canonical decimal string assigned on result commit, including
   no-capture outcomes; sequence gaps return retryable `409 SEQUENCE_GAP` without mutation.
2. Collection derives capture/Bond/bonus from the locked current owner state. It binds replay to
   `(playerId,encounterId)`, rejects changed bindings, and returns the original immutable receipt
   on exact replay, even if the caller uses a different transport key.
3. Receipt fields are exactly those in rulebook §7.3. Player hashes the ordered fields in
   `docs/player-service/reward-settlement.md` using its documented string/null/instant encoding.
   Confirm the digest vector is the consumer contract and that Collection returns all fields
   needed to reproduce it.
4. Agree Encounter's client azp/sub, recipient public+internal audiences, operation scope,
   verified HTTPS trust, and whether Encounter also needs
   `GET /internal/v1/encounter-captures/{encounterId}` for acknowledgement recovery.
5. Confirm Player accepts `MAX_BOND_DUPLICATE` only when before/after Bond are both 5 with
   exactly one entitlement of 5, and requires explicit `NONE`/0 entitlements for every other
   capture decision including no-capture.

Owner: Encounter Service teammate for result command/sequence and service identity; Player
Service owner for receipt digest/entitlement verification. The gameplay calculations are
already fixed by rulebook §§3.2 and 6–7; no Collection-side outcome or reward formula is proposed.

## Collection component-test wiring request

Repository maintainer/CI owner: wire the Collection image and the Postman/Newman collection into the component workflow, publish the Newman/TLS/migration reports, and update the Player Compose configuration assertions to permit the three Collection services. The repository CI and `.env.example` are outside the Collection implementation scope. Run the collection suite with a verified test CA and a provisioned owner containing one owned and one unowned species; preserve the existing Player assertions and test jobs.

Deployment owner: provide the Collection server keypair with the deployed service DNS SAN and a read-only JVM trust store containing Player and identity-provider issuing certificates. Keep the DB runtime, migrator and bootstrap credentials separate and secret-backed.
