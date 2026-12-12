# Collection Service

## Personal collection

`GET /api/v1/collection` lists only the authenticated caller's monsters. `GET /api/v1/collection/{monsterId}` and `PATCH /api/v1/collection/{monsterId}` use the same owner-scoped lookup and return 404 for a monster owned by someone else. The patch body accepts only `nickname`; `null` clears it. Bond and species are server-controlled.

Collection validates the user JWT and forwards the same bearer token over pinned HTTPS to Player `GET /api/v1/players/me/state` to resolve the canonical UUID. Collection and team requests return 404 when Player has no existing state. Provision the account explicitly through Player before using those routes. The browser token's `aud` claim must include both `COLLECTION_OIDC_AUDIENCE` and `PLAYER_OIDC_AUDIENCE`. Each service validates its own audience. Catalogue reads only require the Collection audience.

## Saved teams and encounter snapshots

Players can save up to five teams with unique names; Collection has no active-team setting. Encounters choose a team by `teamId`. Create with `POST /api/v1/teams` and `{ "name": "Moon Guard", "monsterIds": ["<owned-monster-uuid>"] }`; list with `GET /api/v1/teams`, and use `GET`, `PUT`, or `DELETE /api/v1/teams/{teamId}` for caller-owned teams. A team contains one to the configured maximum of distinct owned monsters. The same owned monster may appear in different teams. Duplicate names return 409 (case-insensitive); reaching the per-player team limit also returns 409.

Set `COLLECTION_TEAM_MAX_TEAMS` (default 5) and `COLLECTION_TEAM_MAX_MEMBERS` (default 3) to configure the limits. Team name length defaults to 80; the allowed character pattern is configured by `collection.team.name-pattern`.

The Encounter service requests a fresh snapshot with `POST /internal/v1/team-snapshots` and `{ "encounterId": "<uuid>", "playerId": "<uuid>", "teamId": "<uuid>", "expectedTeamVersion": 3, "rulesVersion": "v1.0" }`. Collection checks the team version, rules version, configured size limit, and current ownership again before returning ordered member data. A changed/invalid team or member ownership mismatch returns 409. The route requires HTTPS, both Collection audiences, the `collection:team-snapshot:read` scope, and the configured Encounter service identity.

## Internal Encounter API

Encounter calls Collection directly at `https://collection-service:8443`. The public gateway must allowlist public routes only, reject `/internal` and every descendant before forwarding, and never rewrite a public path to an internal route. Keep the service port private. Do not mount these operations under `/api/v1`, publish them in browser clients, or proxy them with gateway credentials.

Use a confidential Keycloak client with service accounts enabled and browser and password flows disabled. Request a client-credentials access token with the scope for the operation. Assign the scopes only to the Encounter service account. Configure the Keycloak realm issuer and its HTTPS JWKS endpoint with `COLLECTION_OIDC_ISSUER` and `COLLECTION_OIDC_JWK_SET_URI`. The JWT must include both `COLLECTION_OIDC_AUDIENCE` and a distinct `COLLECTION_OIDC_INTERNAL_AUDIENCE`. Both operations use the existing Encounter identity settings. Set `COLLECTION_TEAM_SNAPSHOT_CALLER_AZP` to the client ID and `COLLECTION_TEAM_SNAPSHOT_CALLER_SUB` to the service account's exact token subject. Missing caller settings deny access. Missing or invalid tokens return 401. Valid player tokens and service tokens without the required scope return 403.

| Direct request | Required scope | Result |
| --- | --- | --- |
| `GET /internal/players/{playerId}/teams/{teamId}/snapshot` | `collection:team-snapshot:read` | 200 with ordered members, team and rules versions. Missing or wrong-owner team returns 404. Invalid team, size or ownership returns 409. |
| `POST /internal/players/{playerId}/monsters/grant` | `collection:monster-grant:write` | 201 on first grant and 200 with the identical receipt on replay. Unknown species returns 404. |

Store the whole GET response with the encounter. Each member includes the owned `monsterId`, `speciesId`, `baseAttributes` (force, cunning, empathy), `bond`, `speciesVersion` and `entryVersion`. The GET reads current state in one repeatable-read transaction. Use the existing version-checked POST when the caller must reject a stale team selection.

Example grant body

```json
{"speciesId":"10000000-0000-4000-8000-000000000004","idempotencyKey":"encounter-42"}
```

Use the same nonblank key on retries (up to 255 characters, no control characters). The receipt contains `playerId`, `monsterId`, `speciesId` and `idempotencyKey`. A reward starts at Bond 1. Reusing the key for a different species or using a new key for an already owned species returns 409. Another player may use the same key. Apply Flyway V8 before deployment. It enforces unique reward keys per player while preserving shared references for the three starter monsters.

## Starter provisioning

The starter allocation is a backend effect. Player should trigger it after Player has committed the caller's onboarding intent and Charter prerequisite. The frontend may request Player onboarding, but must never call the Collection grant endpoint.

Player calls `PUT /internal/v1/players/{playerId}/starter-grant` with the documented request in `docs/api/collection-starter-consumer.openapi.yaml`. Collection requires HTTPS, the configured Player `azp` and service-account subject, Collection public and internal audiences, and `collection:starter-grant:write`. Collection obtains its own client-credentials token to read Player's onboarding source and verifies the player, grant, rules, policy digest, requested flag, and Charter flag before writing. The first grant atomically stores Mossgrum, Quillwick, and Glimmoth at Bond 1 with an immutable receipt. A retry with the same grant returns the original receipt before another source lookup; concurrent retries are serialized by the permanent per-player receipt constraint.

Configure these values through deployment environment/secrets:

- `COLLECTION_PLAYER_PROFILE_URI` — Player read-only state HTTPS endpoint. Update any overrides of the old provisioning URL to end in `/api/v1/players/me/state`.
- `COLLECTION_PLAYER_ONBOARDING_URI` — Player internal onboarding base URI.
- `COLLECTION_PLAYER_TOKEN_URI` — identity provider token endpoint.
- `COLLECTION_PLAYER_CLIENT_ID` and secret `COLLECTION_PLAYER_CLIENT_SECRET` — Collection service client; the identity provider must issue both Player audiences and `player:onboarding:read`.
- `COLLECTION_OIDC_INTERNAL_AUDIENCE`, `COLLECTION_STARTER_CALLER_AZP`, and `COLLECTION_STARTER_CALLER_SUB` — values matching the Player caller contract exactly.
- `COLLECTION_TEAM_SNAPSHOT_CALLER_AZP` and `COLLECTION_TEAM_SNAPSHOT_CALLER_SUB` — values matching the Encounter snapshot caller identity exactly.
- `COLLECTION_OIDC_ISSUER`, `COLLECTION_OIDC_JWK_SET_URI`, and `COLLECTION_OIDC_AUDIENCE` — Collection's public resource-server validation settings.

Install trusted Player and identity-provider certificates in the runtime trust store. Never use a player token to call the Player onboarding source endpoint, and never put service credentials in source control.

## Test commands

From this directory, run:

```powershell
mvn -B clean test
mvn -B spotbugs:check
```

The PostgreSQL tests use Testcontainers and require a local Docker daemon. `docs/tests/collection-service/collection-service.postman_collection.json` contains valid and invalid examples for the enabled catalogue, personal collection, nickname, and internal starter-grant routes.

## HTTPS runtime and image

The runtime image is pinned and runs as UID/GID 10001 with no-new-privileges-compatible filesystem requirements. The server listens on TLS port 8443; supply a PEM certificate and private key through the existing `COLLECTION_TLS_CERTIFICATE` and `COLLECTION_TLS_PRIVATE_KEY` settings. The certificate SAN must contain the DNS name clients use (for Compose, `collection-service`) and the client must verify that name. Never disable hostname verification.

Starter traffic is disabled by default. Setting `COLLECTION_STARTER_ENABLED=true` requires valid Player, token issuer and JWKS leaf pins at startup. The stock backend Compose overlay keeps starter traffic disabled and requires `COLLECTION_JWKS_TLS_CERTIFICATE_SHA256` for authenticated Collection routes. Set `COLLECTION_PLAYER_TLS_CERTIFICATE_SHA256` for Player-backed identity lookups. See `docs/collection-service/starter-provider-tls.md` for all settings and rotation steps.

Run with a distinct Collection runtime database user, not the bootstrap or migration role. The bootstrap script grants the runtime only the Collection schema/table rights needed by the service; keep migration credentials out of the service container.

## Team API checks

The Postman collection creates, reads, and deletes a named team. It also checks duplicate names, foreign monster IDs, and malformed JWTs. Set `monster_id` to a monster owned by the authenticated player and `other_player_monster_id` to a monster owned by another player. Configure the player and service tokens and use a verified CA bundle with Newman:

```sh
newman run docs/tests/collection-service/collection-service.postman_collection.json \
  --ssl-extra-ca-certs /path/to/collection-test-ca.pem \
  --env-var collection_base_url=https://collection-service:8443
```

The team calls are stateful and should run in collection order: create the team, read it, check duplicate names and foreign monster IDs, then delete it.
