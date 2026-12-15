# Collection Service integration requests

Use the [final review](final-review.md) and [combined-stack checklist](named-team-review.md#final-stack-acceptance) to record results against the same combined revision. These items belong to the respective integration owners.

## Player Service owner

1. After persisting the Charter choice and onboarding request, call `PUT /internal/v1/players/{playerId}/starter-grant` over HTTPS with the [agreed grant contract](../api/collection-starter-consumer.openapi.yaml). Use the configured service identity, both Collection audiences and only `collection:starter-grant:write`. Mark onboarding ready after verifying the receipt. Replay a lost acknowledgement with the same grant.
2. Keep `GET /api/v1/players/me/state` read-only. Verify a new account remains unprovisioned after both `GET /api/v1/collection` and `GET /api/v1/teams` return 404. Check the same calls return empty lists for a provisioned owner before allocation.

## Identity platform / deployment owner

Configure `COLLECTION_OIDC_INTERNAL_AUDIENCE`, `COLLECTION_STARTER_CALLER_AZP`, and `COLLECTION_STARTER_CALLER_SUB` to the exact Player service client identity. Configure the Collection client-credentials token endpoint, `COLLECTION_PLAYER_CLIENT_ID`, and `COLLECTION_PLAYER_CLIENT_SECRET`; the issued token must contain Player's public and internal audiences, the configured Collection azp/service-account sub, and `player:onboarding:read`. Install the Player and identity-provider issuing certificates into the Collection runtime trust store. Keep the client secret in a deployment secret, not a committed environment file.

- Supply a server keypair with the deployed DNS name, separate role credentials and the [required per-host pins and trust anchors](starter-provider-tls.md). Verify rotation on the final stack. The stock backend overlay disables starters. Supply the complete starter settings in the combined deployment.
- Confirm TLS for PostgreSQL, classify stored names and identifiers, and document encryption of sensitive data, backups and restoration checks. Confirm the final backend starts with the required Compose command.

## Gateway / frontend owner

- Forward catalogue, image, personal collection and named-team requests without rewriting to the obsolete single-team route. Validate the Collection certificate, preserve `Location` and the error envelope, and reject `/internal` and every descendant before forwarding.
- Provide browser tokens with Collection and Player public audiences. Verify that Vue selects a saved team by ID, preserves member order and refreshes stale versions. Check with two players through Gateway only. Run [Locust scenarios](../tests/collection-service/README.md#locust-candidates-for-the-gateway-owner) against Gateway.

## CI / repository maintainer

The [workflow](../../.github/workflows/ci.yml) already runs Collection Maven, SpotBugs and the runtime image gate. Retain the final image digest and vulnerability result. Agree how to pin Alpine upgrade revisions while taking security updates. Run the separate [Bruno/Newman checks](../tests/collection-service/README.md) with a fresh disposable fixture per runner. Publish sanitized results alongside the [provider checks](../../tests/integration/collection-gameplay/README.md) and migration evidence.

## Encounter and Player integration

Use the [Collection API](../openapi/collection-service.yaml) and [deployment settings](../../services/collection-service/README.md#internal-encounter-api). Run migrations through V11 before testing.

- Encounter sends the selected `teamId`, expected team version, player ID, encounter ID and rules version to `POST /internal/v1/team-snapshots`. Retain the encounter ID across retries. The first successful admission freezes the ordered members and Collection result sequence.
- Send every committed result, including no-capture outcomes, to `PUT /internal/v1/encounter-captures/{encounterId}`. Retry an unchanged command after a lost acknowledgement. On `SEQUENCE_GAP`, settle earlier results for that player first.
- Player retrieves `GET /internal/v1/encounter-captures/{encounterId}` with its read-only identity and verifies the [receipt digest and entitlement](../player-service/reward-settlement.md) before settling Standing.
- Identity owners should confirm issuance of the signed `player_id` claim for Encounter calls. Collection checks this binding and rejects a missing claim. Player's separate verifier can read receipts without it. Exercise both identities and mismatched claims in the live provider suite.
