# Starter provider HTTPS trust and deployment handoff

Collection uses verified HTTPS for its outbound Player profile/onboarding requests and identity-provider token request. The outbound client performs the JVM certificate-chain validation, HTTPS hostname verification, and a configured SHA-256 pin check against the presented leaf certificate. It does not install a trust-all manager or disable hostname checks.

Configure these deployment values:

- `COLLECTION_PLAYER_PROFILE_URI` must point to the approved Player HTTPS state endpoint (`/api/v1/players/me/state`). `COLLECTION_PLAYER_ONBOARDING_URI` must point to the approved internal onboarding HTTPS endpoint.
- `COLLECTION_PLAYER_TOKEN_URI` must point to the approved identity-provider HTTPS origin.
- `COLLECTION_PLAYER_TLS_CERTIFICATE_SHA256` is the Player leaf certificate's 64-character hexadecimal SHA-256 digest.
- `COLLECTION_IDENTITY_TLS_CERTIFICATE_SHA256` is the identity-provider leaf certificate's 64-character hexadecimal SHA-256 digest.
- `COLLECTION_OIDC_JWK_SET_URI` is the approved HTTPS JWKS endpoint. Set `COLLECTION_JWKS_TLS_CERTIFICATE_SHA256` to its leaf digest separately, even when it shares the token endpoint's hostname and leaf.
- `COLLECTION_STARTER_ENABLED` defaults to `false`. Set it to `true` in the acceptance environment to allow authorized starter grants. When enabled, all three leaf pin settings are required at startup.
- `COLLECTION_PLAYER_CLIENT_ID` and `COLLECTION_PLAYER_CLIENT_SECRET` are the Collection client-credentials pair for Player's onboarding-read API. Store the secret in a deployment secret.
- `COLLECTION_STARTER_CALLER_AZP` and `COLLECTION_STARTER_CALLER_SUB` must match the Player client identity that calls the starter grant endpoint.
- The token endpoint must issue the Collection source token with Player's public and distinct internal audiences, the configured Collection client `azp`/service subject, and `player:onboarding:read`. Collection requests that scope with `client_credentials`.
- The JVM trust store must trust the presented certificate chain. Pinning is an additional per-host check and does not replace certificate validity, trust-chain or hostname validation.
- During the documented overlap, configure only the approved current and next digests as a comma-separated pair. Once the new leaf is active, remove the retired digest and restart Collection with only the new pin. New connections presenting the retired leaf will fail.

An absent or mismatched pin fails closed when connecting to that HTTPS host. TLS failures from the Player or identity provider are surfaced as a retryable service-unavailable response and cannot authorize a starter grant. Exact active pins and trust-store certificates are deployment configuration; never commit them as credentials.

The JWT decoder uses a dedicated HTTPS client. It requires a matching JWKS leaf pin in addition to verifying the certificate chain and hostname. With starter traffic disabled and no JWKS pin configured, Collection can start, but remote JWKS retrieval fails closed. Malformed configured pins fail startup in either mode.

## Owner handoff

Player and identity owners: confirm the Player and identity-provider origins, the client-credentials secret delivery, required audience/scope/client-identity claims, active leaf SHA-256 pins, trust-store material, and rotation/retirement window. The trust store must contain the required trust anchor for each service certificate.

CI / PR #14 owner: pass those exact origin, trust-store and pin settings to the real-provider harness. Add real HTTPS cases for a wrong-host certificate, an untrusted leaf, an expired leaf, and a retired leaf. Keep the source and token HTTPS calls real in that job. The harness and Player-owned configuration are outside Collection's permitted edit scope and were not changed here.

Iheb / PR #14 owner: rerun all 13 real-provider acceptance cases against the exact corrected Collection SHA after the JWKS and startup-pin policies are confirmed. Preserve the existing assertions and keep starter traffic disabled until the complete suite passes.
