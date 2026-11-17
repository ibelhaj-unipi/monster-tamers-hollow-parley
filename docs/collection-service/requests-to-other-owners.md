# Collection Service integration requests

These requests are prerequisites for enabling the currently disabled owner-specific and internal-effect routes. The Collection Service branch contains no changes to Player, Encounter, Gateway, or CI files.

## Player Service owner — IHEB

1. Confirm or publish the trusted mapping operation that resolves validated JWT `(iss, sub)` to canonical `playerId`. The current Collection Service does not assume a `player_id` token claim. Include the internal caller audience, `azp`/`sub`, scope, HTTPS certificate identity, response schema and 404/503 behavior. This unblocks `GET /api/v1/collection/me` and `GET|PUT /api/v1/teams/me` without trusting caller-supplied player IDs.
2. For the Player-owned consumer contract at commit `358ee40`, publish the authenticated onboarding source lookup consumed by `PUT /internal/v1/players/{playerId}/starter-grant`: method/path, caller identity, audience/scope, and immutable player/grant/rules/policy/Charter prerequisite fields. Collection will implement the consumer contract only after the source contract is available; do not call the current generic grant route (it has been removed).

## Encounter Service owner — KUMAR

Publish the Collection recipient JWT contract for `POST /internal/v1/team-snapshots`, `PUT /internal/v1/encounter-captures/{encounterId}`, and `GET /internal/v1/encounter-captures/{encounterId}`: exact Encounter `azp` and `sub`, Collection public and internal audiences, per-operation scopes, required `exp`/`iat` policy, verified TLS identity, and immutable request/receipt schemas. Capture commands must bind player, encounter, contiguous `resultSeq`, result digest, rules/policy versions, outcome, tier and species. Collection will keep these routes denied until the contract is agreed and source/result binding can be verified.

## Gateway/Vue owner — ASAD

Add Gateway forwarding for the documented authenticated `GET /api/v1/species`, `GET /api/v1/species/{speciesId}`, and `GET /api/v1/species/{speciesId}/image` routes. Configure certificate verification/pinning for `collection-service`'s self-signed certificate and preserve the shared `{code,message,retryable,correlationId}` error body. Do not route the disabled collection/team or internal-effect paths yet.

## CI/repository maintainer

Add the Collection Maven unit/controller and Testcontainers suites, SpotBugs, dependency analysis, and built-image vulnerability checks to CI. This request belongs in workflow files, which are outside the Collection Service change scope.

Update `tests/component/player-service/test_compose_configuration.py` to allow the separately owned Collection services in the repository Compose model. Its current exact-set assertion expects only `player-postgres`, `player-migrator`, and `player-service`, so it rejects a valid Compose model once interpolation succeeds. Keep the Player-specific assertions scoped to the Player services. This test file is outside the Collection Service change scope.

Investigate the Player Maven bootstrap failure in GitHub Actions: `services/player-service/.mvn/wrapper/maven-wrapper.properties` points at the Maven 3.10.0 ZIP on Maven Central, and the reported `wget: Failed to fetch` output does not include the HTTP status or connection cause. Capture the download response/status in CI and, if Central is unavailable to the runner, switch the Player-owned wrapper to the Apache Maven distribution URL with its published checksum. The wrapper and workflow are outside the Collection Service change scope.

## Repository configuration owner

Add the Collection environment variable placeholders and TLS certificate/key paths to `.env.example`, following the existing Player placeholder convention. The Collection Compose entries now have clearly marked local placeholders so `docker compose --env-file .env.example config --format json` can inspect the shared model without Collection settings; replace them with local environment values and certificate paths before starting Collection. `.env.example` is outside the Collection Service change scope.
