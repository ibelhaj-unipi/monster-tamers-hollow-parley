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
