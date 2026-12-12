# Collection Service integration requests

These requests identify work owned by Player, Gateway, platform configuration, or CI.

## Player Service owner

1. Call `PUT /internal/v1/players/{playerId}/starter-grant` after Player has persisted a READY onboarding intent. Use the exact contract in `docs/api/collection-starter-consumer.openapi.yaml` from commit `0d77a3f`, including Player azp/sub, both Collection audiences, `collection:starter-grant:write`, HTTPS, and the fixed grant ID/rules/policy fields. The starter route is internal-only; do not invoke it from Vue or forward a player's token to it.
2. Personal Collection and team routes resolve canonical player identity by forwarding the authenticated browser JWT to Player `GET /api/v1/players/me/state`. Configure browser tokens with both public service audiences. Point `COLLECTION_PLAYER_PROFILE_URI` to that HTTPS state endpoint and configure the Player leaf pin.

## Identity platform / deployment owner

Configure `COLLECTION_OIDC_INTERNAL_AUDIENCE`, `COLLECTION_STARTER_CALLER_AZP`, and `COLLECTION_STARTER_CALLER_SUB` to the exact Player service client identity. Configure the Collection client-credentials token endpoint, `COLLECTION_PLAYER_CLIENT_ID`, and `COLLECTION_PLAYER_CLIENT_SECRET`; the issued token must contain Player's public and internal audiences, the configured Collection azp/service-account sub, and `player:onboarding:read`. Install the Player and identity-provider issuing certificates into the Collection runtime trust store. Keep the client secret in a deployment secret, not a committed environment file.

## Gateway / frontend owner

Forward authenticated HTTPS requests for `/api/v1/collection` and `/api/v1/collection/{monsterId}` to Collection, preserving the shared `{code,message,retryable,correlationId}` body and validating the Collection certificate. Never expose `/internal/v1/**` through the Gateway. The frontend may call Player onboarding, but Player must trigger the starter grant after it verifies READY.

## CI / repository maintainer

Run the Collection unit/controller tests, PostgreSQL Testcontainers suite, SpotBugs, dependency analysis, and image vulnerability checks in CI. The workflow is outside the Collection change scope.

The Player Maven wrapper download failure reported separately is also owned by the Player/CI maintainers. The reported log omitted the HTTP status; capture that status before changing the wrapper distribution URL.
## Encounter and Player integration

Use the [Collection API](../openapi/collection-service.yaml) and [deployment settings](../../services/collection-service/README.md#internal-encounter-api). Run migrations through V10 before testing.

- Encounter sends the selected `teamId`, expected team version, player ID, encounter ID and rules version to `POST /internal/v1/team-snapshots`. Retain the encounter ID across retries. The first successful admission freezes the ordered members and Collection result sequence.
- Send every committed result, including no-capture outcomes, to `PUT /internal/v1/encounter-captures/{encounterId}`. Retry an unchanged command after a lost acknowledgement. On `SEQUENCE_GAP`, settle earlier results for that player first.
- Player retrieves `GET /internal/v1/encounter-captures/{encounterId}` with its read-only identity and verifies the [receipt digest and entitlement](../player-service/reward-settlement.md) before settling Standing.
- Identity owners should confirm issuance of the signed `player_id` claim for Encounter calls. Collection checks this binding and rejects a missing claim. Player's separate verifier can read receipts without it. Exercise both identities and mismatched claims in the live provider suite.

## Collection component-test wiring request

Repository maintainer/CI owner: wire the Collection image and the Postman/Newman collection into the component workflow, publish the Newman/TLS/migration reports, and update the Player Compose configuration assertions to permit the three Collection services. The repository CI and `.env.example` are outside the Collection implementation scope. Run the collection suite with a verified test CA and a provisioned player, one monster owned by that player, and one owned by another player; preserve the existing Player assertions and test jobs.

Deployment owner: provide the Collection server keypair with the deployed service DNS SAN and a read-only JVM trust store containing Player and identity-provider issuing certificates. Keep the DB runtime, migrator and bootstrap credentials separate and secret-backed.

## Platform / Player / Gateway follow-up from provider review

Platform owner (ADR-0002 / GitHub #6) and full backend Compose owner (GitHub #28): Collection's outbound Player-profile, Player-onboarding and identity-token hops currently use the default JVM trust manager. Please provide the approved shared pinning implementation/config contract for exact per-host self-signed leaf pins, hostname and validity checks, pin rotation, and rejection of retired certificates. Collection needs pins only for its actual outbound hosts (`player-service` and the configured identity-provider host). We will add wrong-host, untrusted-leaf, expired and retired-leaf negative tests against that agreed configuration; no trust-all or insecure fallback is acceptable.

Player owner: confirm the behavior of `POST /api/v1/players/me` when called by Collection's authenticated collection reads. It provisions a profile as well as returning one, so the Collection lookup is not side-effect free. Confirm whether that behavior is intended for this consumer or provide an approved read-only identity-resolution API/contract. Gateway/identity owner: ensure browser tokens routed to Collection carry both the Collection resource audience and the Player audience required by the forwarded request, without widening the internal service scopes.

CI/repository owner: this checkout does not contain `CollectionProviderContractTests` from test PR #14 and CI currently reports only Player. Please run the complete Collection Maven/SpotBugs/migration jobs and the real-provider contract suite against the exact Collection artifact SHA, preserving the existing three real-provider assertions. Keep source/token HTTPS calls real in that harness; doubles may be used only in isolated unit/component tests. Publish the test SHA and signed-token/TLS results with the job.
