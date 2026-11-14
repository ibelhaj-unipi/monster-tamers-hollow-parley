# Collection Service

## Personal collection

`GET /api/v1/collection` lists only the authenticated caller's monsters. `GET /api/v1/collection/{monsterId}` and `PATCH /api/v1/collection/{monsterId}` use the same owner-scoped lookup and return 404 for a monster owned by someone else. The patch body accepts only `nickname`; `null` clears it. Bond and species are server-controlled.

Collection validates the user JWT and forwards that same bearer token over HTTPS to Player `POST /api/v1/players/me` to resolve the canonical Player UUID. This Player endpoint provisions or returns the profile, so the recommended onboarding order is for Player to provision the profile first. Configure `COLLECTION_PLAYER_PROFILE_URI`; do not disable TLS verification. User JWTs presented to Collection need the Player audience as well as the Collection audience.

## Starter provisioning

The starter allocation is a backend effect. Player should trigger it after Player has committed the caller's onboarding intent and Charter prerequisite. The frontend may request Player onboarding, but must never call the Collection grant endpoint.

Player calls `PUT /internal/v1/players/{playerId}/starter-grant` with the documented request in `docs/api/collection-starter-consumer.openapi.yaml`. Collection requires HTTPS, the configured Player `azp` and service-account subject, Collection public and internal audiences, and `collection:starter-grant:write`. Collection obtains its own client-credentials token to read Player's onboarding source and verifies the player, grant, rules, policy digest, requested flag, and Charter flag before writing. The first grant atomically stores Mossgrum, Quillwick, and Glimmoth at Bond 1 with an immutable receipt. A retry with the same grant returns the original receipt before another source lookup; concurrent retries are serialized by the permanent per-player receipt constraint.

Configure these values through deployment environment/secrets:

- `COLLECTION_PLAYER_PROFILE_URI` — Player self-profile HTTPS endpoint.
- `COLLECTION_PLAYER_ONBOARDING_URI` — Player internal onboarding base URI.
- `COLLECTION_PLAYER_TOKEN_URI` — identity provider token endpoint.
- `COLLECTION_PLAYER_CLIENT_ID` and secret `COLLECTION_PLAYER_CLIENT_SECRET` — Collection service client; the identity provider must issue both Player audiences and `player:onboarding:read`.
- `COLLECTION_OIDC_INTERNAL_AUDIENCE`, `COLLECTION_STARTER_CALLER_AZP`, and `COLLECTION_STARTER_CALLER_SUB` — values matching the Player caller contract exactly.
- `COLLECTION_OIDC_ISSUER`, `COLLECTION_OIDC_JWK_SET_URI`, and `COLLECTION_OIDC_AUDIENCE` — Collection's public resource-server validation settings.

Install trusted Player and identity-provider certificates in the runtime trust store. Never use a player token to call the Player onboarding source endpoint, and never put service credentials in source control.

## Test commands

From this directory, run:

```powershell
mvn -B clean test
mvn -B spotbugs:check
```

The PostgreSQL tests use Testcontainers and require a local Docker daemon. `docs/tests/collection-service/collection-service.postman_collection.json` contains valid and invalid examples for the enabled catalogue, personal collection, nickname, and internal starter-grant routes.
