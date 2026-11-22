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

## HTTPS runtime and image

The runtime image is pinned and runs as UID/GID 10001 with no-new-privileges-compatible filesystem requirements. The server listens on TLS port 8443; supply a PEM certificate and private key through the existing `COLLECTION_TLS_CERTIFICATE` and `COLLECTION_TLS_PRIVATE_KEY` settings. The certificate SAN must contain the DNS name clients use (for Compose, `collection-service`) and the client must verify that name. Never disable hostname verification.

For outbound Player and identity-provider HTTPS calls, install their issuing CA/certificates in the JVM trust store. For a PKCS12 trust store, configure `JAVA_TOOL_OPTIONS` with `-Djavax.net.ssl.trustStore=/trust/collection-trust.p12 -Djavax.net.ssl.trustStorePassword=<deployment-secret> -Djavax.net.ssl.trustStoreType=PKCS12`. Mount the trust store read-only and supply its password as a secret. The Java HTTPS clients use the default JVM trust manager; there is no trust-all mode or insecure flag.

Run with a distinct Collection runtime database user, not the bootstrap or migration role. The bootstrap script grants the runtime only the Collection schema/table rights needed by the service; keep migration credentials out of the service container.

## Team API checks

The Postman collection includes ordered-team save/read, stale-version, unowned-species, malformed-JWT and owner-isolation checks. Before running, provision a player with at least one species and configure `owned_species_id`, `unowned_species_id`, and the corresponding player/service tokens. Import the collection and use a verified local CA; do not enable Postman's �disable SSL certificate verification�. Run with Newman and an explicit CA bundle:

```sh
newman run docs/tests/collection-service/collection-service.postman_collection.json \
  --ssl-extra-ca-certs /path/to/collection-test-ca.pem \
  --env-var collection_base_url=https://collection-service:8443
```

The team calls are stateful and should run in collection order: save the initial team, read it, then check stale and unowned writes.
