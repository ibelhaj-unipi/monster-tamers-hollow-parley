# Starter provider HTTPS trust and deployment handoff

Collection uses verified HTTPS for its outbound Player profile/onboarding requests and identity-provider token request. The outbound client performs the JVM certificate-chain validation, HTTPS hostname verification, and a configured SHA-256 pin check against the presented leaf certificate. It does not install a trust-all manager or disable hostname checks.

Configure these deployment values:

- `COLLECTION_PLAYER_PROFILE_URI` and `COLLECTION_PLAYER_ONBOARDING_URI` must point to the approved Player HTTPS origin.
- `COLLECTION_PLAYER_TOKEN_URI` must point to the approved identity-provider HTTPS origin.
- `COLLECTION_PLAYER_TLS_CERTIFICATE_SHA256` is the Player leaf certificate's 64-character hexadecimal SHA-256 digest.
- `COLLECTION_IDENTITY_TLS_CERTIFICATE_SHA256` is the identity-provider leaf certificate's 64-character hexadecimal SHA-256 digest.
- `COLLECTION_PLAYER_CLIENT_ID` and `COLLECTION_PLAYER_CLIENT_SECRET` are the Collection client-credentials pair for Player's onboarding-read API. Store the secret in a deployment secret.
- `COLLECTION_STARTER_CALLER_AZP` and `COLLECTION_STARTER_CALLER_SUB` must match the Player client identity that calls the starter grant endpoint.
- The token endpoint must issue the Collection source token with Player's public and distinct internal audiences, the configured Collection client `azp`/service subject, and `player:onboarding:read`. Collection requests that scope with `client_credentials`.
- The JVM trust store must trust the presented certificate chain. Pinning is an additional per-host check and does not replace certificate validity, trust-chain or hostname validation.
- A comma-separated list of digests is accepted only for an explicitly coordinated certificate rotation. Remove the retired digest after rotation; the retired certificate will then fail the pin check.

An absent or mismatched pin fails closed when connecting to that HTTPS host. TLS failures from the Player or identity provider are surfaced as a retryable service-unavailable response and cannot authorize a starter grant. Exact active pins and trust-store certificates are deployment configuration; never commit them as credentials.

## Policy decisions still required

The JWT decoder fetches signing keys through a separate `NimbusJwtDecoder.withJwkSetUri(...)` client. The Player and identity leaf pins above do not cover that JWKS connection. Asad and the identity owner need to confirm whether the JWKS origin uses standard JVM HTTPS trust and hostname verification or also requires an explicit leaf pin. If pinning is required, record its host-specific pin input, rotation overlap, retired-leaf rejection and real HTTPS test coverage before enabling starter traffic. Do not infer the JWKS policy from the Player or token-endpoint pins.

The current outbound client rejects malformed configured pins while creating the client, but accepts a missing pin value at startup; a request to that host then fails closed because no pin is available. Collection has no explicit starter-traffic enable switch today, so it cannot condition startup validation on that setting. Asad and the platform owner need to confirm whether missing required pins must fail startup whenever starter traffic is enabled. If yes, agree on the enablement property and required per-origin pin set before adding startup validation and its startup test. Until then, keep starter traffic disabled in deployed environments without all approved pins.

## Owner handoff

Player and identity owners: confirm the Player and identity-provider origins, the client-credentials secret delivery, required audience/scope/client-identity claims, active leaf SHA-256 pins, trust-store material, and rotation/retirement window. The trust store must contain the required trust anchor for each service certificate.

CI / PR #14 owner: pass those exact origin, trust-store and pin settings to the real-provider harness. Add real HTTPS cases for a wrong-host certificate, an untrusted leaf, an expired leaf, and a retired leaf. Keep the source and token HTTPS calls real in that job. The harness and Player-owned configuration are outside Collection's permitted edit scope and were not changed here.

Iheb / PR #14 owner: rerun all 13 real-provider acceptance cases against the exact corrected Collection SHA after the JWKS and startup-pin policies are confirmed. Preserve the existing assertions and keep starter traffic disabled until the complete suite passes.
