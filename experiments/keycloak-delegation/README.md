# Player-bound Keycloak delegation proof

The isolated Encounter consumer and its verification boundaries are documented in [encounter-adapter.md](encounter-adapter.md).

Status: isolated local experiment for Q7 (#18, #58 and ADR #5). No production deployment, feature flag or recipient authorization is changed. These endpoints exist only after installing this provider in a disposable Keycloak 26.3.3 instance. They are a proposed issuance contract, not part of today's deployed API.

The provider authenticates the configured confidential Encounter client through Keycloak's client-authentication flow over HTTPS. On reservation creation it validates a signed, active browser access token and live Keycloak browser session, then independently calls Player's authenticated `GET /api/v1/players/me/state` through verified HTTPS. Player must already exist, have a Charter, use rules v1.0 and be READY. No player UUID, audience, scope or service subject supplied by the caller is trusted.

It stores a delegation in Keycloak's own database with immutable realm, issuer, client, service-account subject, canonical player, user subject, reservation and expiry. It stores no browser token. A database lock on the authenticated client serializes reservation creation across processes; a unique constraint permanently prevents a second grant for the same client/reservation. Recovery reads the existing metadata without calling Player. Exact PUT replay compares the signed user identity before returning the existing grant; after logout or proof expiry, use GET recovery instead.

Issuance uses Keycloak's realm signing provider. Tokens retain Encounter's service-account `sub` and `azp`, have one server-selected operation scope, the recipient's public and internal audiences, signed `player_id`, and at most 60 seconds of lifetime, capped by the delegation expiry. Renewal does not need a browser token. Closure, disabled users/clients, realm/client not-before changes and expiry prevent new tokens. Previously issued JWTs remain valid until their expiry plus the recipients' existing 30-second tolerance; this is not immediate revocation.

## Proposed private API

Base: `/auth/realms/{realm}/encounter-delegations`. All calls require HTTPS and HTTP Basic client authentication for the configured confidential client. Do not send secrets over HTTP. Gateway must deny this entire realm subpath; call Keycloak through a private, trusted HTTPS origin. The reconciled browser branch includes that deny rule. The current unmerged Gateway foundation alone does not provide it.

- `PUT /reservations/{uuid}` with `{rulesVersion:"v1.0",userToken:"<browser access token>"}` returns 201 on creation or 200 for a matching replay. Unknown fields, conflicting identities and invalid proofs are rejected. No raw proof is persisted or returned.
- `GET /reservations/{uuid}` recovers the original grant metadata for the authenticated client, including after a lost creation acknowledgement or browser logout.
- `POST /grants/{grantId}/token` with `{operation:"player-snapshot"}` returns `{access_token,token_type,expires_in}`. Supported operations: `player-snapshot`, `team-snapshot`, `capture-write`, `capture-read`, `standing-write`, `standing-read`. No arbitrary scope, audience or player parameter is accepted.
- `DELETE /grants/{grantId}` closes a grant permanently and is idempotent. It cannot be reopened or extend its deadline.

Metadata is `{grantId,reservationId,playerId,createdAt,expiresAt,status}`. Times are Unix seconds; status is ACTIVE, CLOSED or EXPIRED. Responses use `Cache-Control: no-store`. Cross-client handles are not disclosed.

## Build and configuration

From the repository root with JDK 21:

```sh
sh services/player-service/mvnw -f experiments/keycloak-delegation/pom.xml clean package spotbugs:check
```

Only the provider JAR belongs in the disposable Keycloak `providers` directory; dependencies are supplied by Keycloak, and test dependencies are not packaged. Keycloak's custom JPA provider applies `META-INF/mt-delegation-changelog.xml` to its own database. This changes no Player, Collection or Encounter migration. Keep the identity migration process distinct from its restricted runtime account.

The API is disabled unless `MT_DELEGATION_ENABLED=true`. Required configuration is `MT_DELEGATION_ISSUER` (the permanent HTTPS issuer), `MT_DELEGATION_PLAYER_ORIGIN` (HTTPS origin only) and `MT_DELEGATION_PLAYER_CERTIFICATE` (trusted Player certificate/CA). `MT_DELEGATION_CLIENT_ID` defaults to `encounter-service`. `MT_DELEGATION_SECONDS` defaults to 300 and is bounded to 1–3600 for experiments; this is not an approved production retry window. No browser token, client secret or signing key is committed.

## Acceptance limits

This experiment validates authorization of a reservation, not the existence of an authoritative Encounter admission/result. Current recipients bind service tokens to a player, not cryptographically to one reservation. The extra signed reservation/delegation claims are not enforced by them. Agree with the service owners on the admission boundary, retry window, completion/revocation responsibility and any stronger result binding before activation.

Encounter still needs an operation-aware credential adapter and durable grant linkage; `ServiceCredentials.bearer(target, playerId)` does not carry reservation or delegation context. No production worker is enabled by this module. Full two-player real engine/snapshot/capture/Standing recovery, issuer restart and adversarial acceptance remain mandatory before claiming Q7 integration complete.

## Reproduce the real-provider proof

The runner needs a checkout containing the reconciled browser/Gateway application (the exact tested commit is recorded in `integration/application-commit.txt`) and a pristine Keycloak 26.3.3 distribution. Build Gateway and all three service JARs from that checkout first. This dependency is explicit because Gateway is not on current main. Publish the recorded application commit before opening the provider PR; the real CI job checks out that SHA and must fail if it is unavailable.

```sh
export JAVA_HOME=/path/to/jdk-21
# In the application checkout:
(cd gateway && sh ../mvnw -B -DskipTests package)
for service in player collection encounter; do
  (cd "services/$service-service" && sh ./mvnw -B -DskipTests package)
done
# In this module's repository checkout, after building the provider:
python3 experiments/keycloak-delegation/integration/run.py \
  --application-checkout /path/to/verified-application \
  --keycloak-home /path/to/keycloak-26.3.3 \
  --provider-jar "$PWD/experiments/keycloak-delegation/target/keycloak-delegation-proof-0.0.1-SNAPSHOT.jar" \
  --report-directory /tmp/delegation-proof-results
```

Linux, Docker and OpenSSL are required. The fixture reserves loopback ports 8099, 8990, 8444 and 9440–9443. It creates private temporary credentials, copies the supplied application JARs, starts service-owned databases and applies actual service migrations. Identity bootstrap runs with its migration account; acceptance starts only after Keycloak restarts under a separate runtime account whose DDL denial is checked. Bootstrap admin credentials are removed from its runtime environment.

Admin setup, client authentication, PKCE login, Gateway upstreams, Player lookup and service calls use verified HTTPS. A loopback HTTP listener exists only for the negative cleartext test, which sends no client secret and must reject a forged forwarded-protocol header. No shared trust store, browser security setting or production configuration is changed. All services, database containers, keys and credentials are removed on exit; the retained report contains checks and artifact hashes only.

The proof uses real Keycloak signing, real PostgreSQL storage, Player and Collection filters and snapshots. A TLS fault relay commits a real reservation before discarding its acknowledgement. The suite also exercises concurrent/replayed creation, swapped players, invalid clients/operations/scopes/audiences, Player outage, logout, identity restart, signing-key rotation, closure and expiry. It checks Player progression is unchanged. It does not resolve an Encounter or apply capture/Standing effects.

`Experimental player delegation` CI keeps unit/contract checks separate from real-provider acceptance. Both must pass for this experiment; successful packaging with `-DskipTests` does not replace the ordinary service regression workflows. Only the sanitized proof JSON is uploaded, never process logs or private state.

An expired delegation does not authorize discarding durable Encounter intents or altering receipts. Reauthorization and recovery after the fixed window remain policy and adapter work. Do not enable production settlement until that behavior and full capture/Standing recovery have been agreed and verified.

Local verification on 15 December 2026: 17 unit tests passed with no skips, SpotBugs reported zero findings, and all 12 live proof stages passed against application commit `f23bd0c`. The proposed OpenAPI 3.1 document, Python checks, workflow parity and actionlint passed. The retained JSON records exact provider/application JAR hashes; keep it outside Git. Hosted checks have not run for this unpublished experiment.
