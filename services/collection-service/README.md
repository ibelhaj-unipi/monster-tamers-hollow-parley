# Collection Service

Collection owns the species catalogue, each player's monsters and Bond levels, and named teams. Player supplies canonical identities and onboarding intent. Encounter selects a team and submits committed results. Collection freezes the selection and records the reward decision so retries cannot award it twice.

[OpenAPI 3.1](../../docs/openapi/collection-service.yaml) · [API tests](../../docs/tests/collection-service/README.md) · [Acceptance proposals](../../docs/collection-service/acceptance.md) · [Design decisions](../../docs/collection-service/design-decisions.md) · [Final review](../../docs/collection-service/final-review.md)

## Get Started

Install JDK 21, Docker with Compose v2 and OpenSSL. Run these commands in a POSIX shell from the repository root. The Maven wrapper downloads the pinned Maven distribution on first use. Windows users can run `mvnw.cmd` from the service directory.

```sh
cd services/collection-service
sh ./mvnw -B clean verify spotbugs:check
docker build -t collection-service:local .
cd ../..
```

The build produces `services/collection-service/target/collection-service-0.0.1-SNAPSHOT.jar`. PostgreSQL tests need Docker. To start the service, follow [local TLS setup](#local-tls-setup) and [deployment](#deployment-and-data-handling). The overlay starts PostgreSQL, waits for the migrator to finish and then starts the application. Check the service's health in Compose. A healthy listener alone does not establish that Player and the issuer are reachable.

## Data model

PostgreSQL schema `collection_service` is managed by a separate Flyway command. The application runs with restricted privileges and schema generation disabled.

| Tables | What they preserve |
| --- | --- |
| `species` | Ten seeded definitions with a version, SVG reference, Force, Cunning, Empathy, habitat, trait and rarity. |
| `owned_monster` | One entry per player and species, with its own monster ID, optional nickname, Bond, acquisition source and entry version. |
| `team`, `team_member` | Player-scoped name, rules, validity, version and ordered references to owned monsters. Position 1 is Lead. |
| `starter_grant_receipt` | Permanent proof of the initial allocation for a player. |
| `team_snapshot` | Frozen members, versions and applied result sequence for an encounter. |
| `capture_receipt`, `capture_outbox` | Immutable settlement decision and the associated outbox entry. Player owns Standing. |

## Endpoints

Browser clients use the HTTPS Gateway. Service clients use the private HTTPS origin. The [contract](../../docs/openapi/collection-service.yaml) covers request bodies, error examples and bearer schemes. Only health allows anonymous access.

| Method and path | Caller | Success |
| --- | --- | --- |
| `GET /api/v1/health` | Anyone | 200 with `status: UP` |
| `GET /api/v1/species?limit=5` | Browser | 200 with `items` and opaque `nextCursor`. Pass it as `cursor` until null. |
| `GET /api/v1/species/{speciesId}` | Browser | 200 species details |
| `GET /api/v1/species/{speciesId}/image` | Browser | 200 SVG |
| `GET /api/v1/collection` | Browser | 200 owned entries |
| `GET /api/v1/collection/{monsterId}` | Browser | 200 owned entry with species |
| `PATCH /api/v1/collection/{monsterId}` | Browser | 200 updated nickname |
| `GET /api/v1/teams` | Browser | 200 named teams in creation order |
| `POST /api/v1/teams` | Browser | 201 with team and `Location` |
| `GET /api/v1/teams/{teamId}` | Browser | 200 team with validity and version |
| `PUT /api/v1/teams/{teamId}` | Browser | 200 after changing name, full ordered roster or both |
| `DELETE /api/v1/teams/{teamId}` | Browser | 204 with no body |
| `PUT /internal/v1/players/{playerId}/starter-grant` | Player | 201 or 200 replay |
| `GET /internal/players/{playerId}/teams/{teamId}/snapshot` | Encounter | 200 current team |
| `POST /internal/v1/team-snapshots` | Encounter | 201 frozen snapshot or 200 replay |
| `PUT /internal/v1/encounter-captures/{encounterId}` | Encounter | 201 receipt or 200 replay |
| `GET /internal/v1/encounter-captures/{encounterId}` | Player or Encounter | 200 original receipt |
| `POST /internal/players/{playerId}/monsters/grant` | Encounter, legacy scope | 201 grant or 200 replay |

## Configuration

These are application settings from [application.yml](src/main/resources/application.yml) and inputs to the [backend overlay](../../compose.backend.yaml). The overlay passes only its declared variables. Additional settings such as team limits and starter credentials require explicit injection into the service environment.

| Settings | Use |
| --- | --- |
| `COLLECTION_DB_NAME`, `COLLECTION_DB_ADMIN_USER`, `COLLECTION_DB_ADMIN_PASSWORD` | Compose database bootstrap only. Use three distinct database roles. |
| `COLLECTION_DB_URL`, `COLLECTION_DB_MIGRATION_USER`, `COLLECTION_DB_MIGRATION_PASSWORD` | JDBC URL and credentials for the schema owner. Compose supplies the URL on `collection-postgres:5432`. Standalone default is `jdbc:postgresql://localhost:5432/collection_db`. |
| `COLLECTION_DB_RUNTIME_USER`, `COLLECTION_DB_RUNTIME_PASSWORD` | Required application login. The migrator also needs the role name for grants. |
| `COLLECTION_TLS_CERTIFICATE`, `COLLECTION_TLS_PRIVATE_KEY` | PEM paths inside the container. Compose mounts the files selected by `COLLECTION_TLS_CERTIFICATE_FILE` and `COLLECTION_TLS_PRIVATE_KEY_FILE`. |
| `COLLECTION_TLS_KEYSTORE`, `COLLECTION_TLS_KEYSTORE_PASSWORD` | Alternative credentials for the `pkcs12` profile. |
| `COLLECTION_OIDC_ISSUER`, `COLLECTION_OIDC_JWK_SET_URI`, `COLLECTION_OIDC_AUDIENCE` | Required JWT settings. Compose prefixes `https://` to `COLLECTION_OIDC_ISSUER_ADDRESS` and `COLLECTION_OIDC_JWKS_ADDRESS`. |
| `COLLECTION_JWKS_TLS_CERTIFICATE_SHA256`, `COLLECTION_PLAYER_TLS_CERTIFICATE_SHA256`, `COLLECTION_IDENTITY_TLS_CERTIFICATE_SHA256` | Separate leaf pins for JWKS, Player and the token endpoint. See [trust setup](../../docs/collection-service/starter-provider-tls.md). |
| `COLLECTION_OIDC_INTERNAL_AUDIENCE` | Distinct additional service audience. See [internal callers](#internal-encounter-api) and [starter settings](#starter-provisioning) for exact identities and credentials. |
| `COLLECTION_CATALOGUE_MAX_LIMIT` | Maximum page size, default 100, configurable up to 500. |
| `COLLECTION_TEAM_MAX_TEAMS`, `COLLECTION_TEAM_MAX_MEMBERS`, `COLLECTION_TEAM_MAX_NAME_LENGTH` | Defaults of 5 teams, 3 members per team and 80 characters per name. |
| `COLLECTION_RULES_VERSION`, `COLLECTION_CONTENT_VERSION`, `COLLECTION_POLICY_DIGEST` | Rules and content default to `v1.0`. Use the same policy digest as Encounter. |
| `COLLECTION_STARTER_ENABLED` | Defaults to false. The stock backend overlay explicitly disables the starter route. |

## Personal collection

`GET /api/v1/collection` lists only the authenticated caller's monsters. `GET /api/v1/collection/{monsterId}` and `PATCH /api/v1/collection/{monsterId}` use the same owner-scoped lookup and return 404 for a monster owned by someone else. The patch body accepts only `nickname`; `null` clears it. Bond and species are server-controlled.

Collection validates the user JWT and forwards the same bearer token over pinned HTTPS to Player `GET /api/v1/players/me/state` to resolve the canonical UUID. Collection and team requests return 404 when Player has no existing state. Provision the account explicitly through Player before using those routes. The browser token's `aud` claim must include both `COLLECTION_OIDC_AUDIENCE` and `PLAYER_OIDC_AUDIENCE`. Each service validates its own audience. Catalogue reads only require the Collection audience.

## Saved teams and encounter snapshots

By default a player may save up to five teams with one to three distinct owned monsters each. The first member is Lead. Teams may share a monster. Use `monsterId` from the personal collection for each member. For example, send this body to `POST /api/v1/teams` after substituting an owned ID.

```json
{"name":"Moon Guard","monsterIds":["20000000-0000-4000-8000-000000000002"]}
```

Duplicate names for the same player (ignoring case) and a sixth team under the default limit return 409. A team name must match `collection.team.name-pattern` after NFC normalization and trimming. On PUT, omitted fields stay unchanged. Supplying `monsterIds` replaces the full roster. Removing a member or deleting a team leaves ownership intact. Each encounter selects a team explicitly.

For admission, send the selected `teamId` and its version as decimal text to Encounter. Encounter requests `POST /internal/v1/team-snapshots` with `{ "encounterId": "<uuid>", "playerId": "<uuid>", "teamId": "<uuid>", "expectedTeamVersion": "3", "rulesVersion": "v1.0" }`. Collection checks ownership, team and rules versions, validity, size and membership. A missing or foreign team returns 404. Stale or invalid selections return 409.

The first successful admission persists the members in position order, their stats and Bond, versions, a snapshot ID and the player's last settled result sequence in one repeatable-read transaction. Exact retries return that snapshot even after edits, deletion, Bond changes or restart. Reusing an encounter ID with different inputs returns 409.

## Internal Encounter API

Encounter calls Collection directly at `https://collection-service:8443`. The public gateway must allowlist public routes only, reject `/internal` and every descendant before forwarding, and never rewrite a public path to an internal route. Keep the service port private. Do not mount these operations under `/api/v1`, publish them in browser clients, or proxy them with gateway credentials.

Use confidential Keycloak clients with service accounts enabled and browser and password flows disabled. Configure `COLLECTION_OIDC_ISSUER`, `COLLECTION_OIDC_JWK_SET_URI` and the JWKS leaf pin `COLLECTION_JWKS_TLS_CERTIFICATE_SHA256`. Require HTTPS and both `COLLECTION_OIDC_AUDIENCE` and a distinct `COLLECTION_OIDC_INTERNAL_AUDIENCE`. Missing caller settings deny access. Missing or invalid tokens return 401. Browser tokens and insufficient scopes return 403.

- Set `COLLECTION_TEAM_SNAPSHOT_CALLER_AZP` and `COLLECTION_TEAM_SNAPSHOT_CALLER_SUB` to Encounter's client ID and exact service account subject. Each Encounter token must include the signed `player_id` of the acting player. A single token mounted at `ENCOUNTER_COLLECTION_TOKEN_FILE` can represent only one player at a time. Multi-player deployments need a credential provider that issues or selects a token for the authenticated player.
- Set `COLLECTION_RECEIPT_CALLER_AZP` and `COLLECTION_RECEIPT_CALLER_SUB` to Player's verifier identity. Give it only `collection:capture:read` for these operations. It can fetch receipts by encounter ID without a player claim. If supplied, the claim must match the receipt.

| Direct request | Required scope | Result |
| --- | --- | --- |
| `POST /internal/v1/team-snapshots` | `collection:team-snapshot:read` | 201 on admission and 200 on exact replay. |
| `PUT /internal/v1/encounter-captures/{encounterId}` | `collection:capture:write` | 201 on settlement and 200 with the identical receipt on replay. |
| `GET /internal/v1/encounter-captures/{encounterId}` | `collection:capture:read` | 200 with the stored receipt for Player or Encounter, 404 if absent. |
| `GET /internal/players/{playerId}/teams/{teamId}/snapshot` | `collection:team-snapshot:read` | 200 with ordered members, team and rules versions. Missing or wrong-owner team returns 404. Invalid team, size or ownership returns 409. |
| `POST /internal/players/{playerId}/monsters/grant` | `collection:monster-grant:write` | 201 on first grant and 200 with the identical receipt on replay. Unknown species returns 404. |

Apply Flyway migrations through V11 before deployment. Align `COLLECTION_RULES_VERSION`, `COLLECTION_CONTENT_VERSION` and `COLLECTION_POLICY_DIGEST` with Encounter. See the [request and response schemas](../../docs/openapi/collection-service.yaml). Submit every committed result in player sequence order starting at "1", including Truce and Rebuff. On retryable 409 `SEQUENCE_GAP`, settle the missing results first. A changed command or reused sequence returns 409 `KEY_CONFLICT`.

Collection commits the receipt, outbox entry and any ownership or Bond change together. An Accord or Flawless Accord creates an unowned species at Bond 1 or increases Bond by one up to 5. Only a duplicate already at 5 earns a 5 Standing entitlement. Player fetches the receipt and [verifies its digest](../../docs/player-service/reward-settlement.md) before applying Standing.

The unversioned GET reads current team state. The legacy grant route has separate permissions and does not settle an encounter. Leave its scope unassigned for ordered settlement.

Example grant body

```json
{"speciesId":"10000000-0000-4000-8000-000000000004","idempotencyKey":"encounter-42"}
```

Use the same nonblank key on retries (up to 255 characters, no control characters). The receipt contains `playerId`, `monsterId`, `speciesId` and `idempotencyKey`. A reward starts at Bond 1. Reusing the key for a different species or using a new key for an already owned species returns 409. Another player may use the same key. Migration V8 enforces unique reward keys per player while preserving shared references for the three starters.

## Starter provisioning

The starter allocation is a backend effect. Player should trigger it after Player has committed the caller's onboarding intent and Charter prerequisite. The frontend may request Player onboarding, but must never call the Collection grant endpoint.

Player calls `PUT /internal/v1/players/{playerId}/starter-grant` using the [starter contract](../../docs/api/collection-starter-consumer.openapi.yaml). Collection requires HTTPS, the configured Player `azp` and service-account subject, both Collection audiences and exactly one scope, `collection:starter-grant:write`.

Collection obtains its own client-credentials token to read Player's onboarding source and verifies the player, grant, rules, policy digest, requested flag and Charter flag before writing. The first grant atomically stores Mossgrum, Quillwick and Glimmoth at Bond 1 with an immutable receipt. A retry with the same grant, rules and policy returns the original receipt before another source lookup. The permanent per-player receipt constraint prevents concurrent retries from allocating a second set.

Inject the following settings through the deployment environment and secret manager.

- `COLLECTION_PLAYER_PROFILE_URI` — Player read-only state HTTPS endpoint. Update any overrides of the old provisioning URL to end in `/api/v1/players/me/state`.
- `COLLECTION_PLAYER_ONBOARDING_URI` — Player internal onboarding base URI.
- `COLLECTION_PLAYER_TOKEN_URI` — identity provider token endpoint.
- `COLLECTION_PLAYER_CLIENT_ID` and secret `COLLECTION_PLAYER_CLIENT_SECRET` — Collection service client. The identity provider must issue both Player audiences and `player:onboarding:read`.
- `COLLECTION_OIDC_INTERNAL_AUDIENCE`, `COLLECTION_STARTER_CALLER_AZP`, and `COLLECTION_STARTER_CALLER_SUB` — values matching the Player caller contract exactly.

Install trusted Player and identity-provider certificates in the runtime trust store. Never use a player token to call the Player onboarding source endpoint, and never put service credentials in source control.

## Test commands

Run the following command from this directory in PowerShell. In a POSIX shell, replace `./mvnw.cmd` with `sh ./mvnw`.

```powershell
./mvnw.cmd -B clean verify spotbugs:check dependency:analyze
```

The PostgreSQL tests use Testcontainers and require a local Docker daemon. To measure line and branch coverage without changing the build, run

```sh
sh ./mvnw -B clean org.jacoco:jacoco-maven-plugin:0.8.13:prepare-agent verify org.jacoco:jacoco-maven-plugin:0.8.13:report
```

Open `target/site/jacoco/index.html`. The optional CLI tests run separately.

For cross-service acceptance, run the [starter and named-team checks](../../tests/integration/collection-gameplay/README.md) against the combined commit. These opt-in tests use disposable PostgreSQL databases, the Player application, a Collection JAR and signed test credentials. The [team review note](../../docs/collection-service/named-team-review.md) lists the separate Gateway and live identity checks.

## HTTPS runtime and image

The runtime image is pinned and runs as UID/GID 10001 with no-new-privileges-compatible filesystem requirements. The server listens on TLS port 8443; supply a PEM certificate and private key through the existing `COLLECTION_TLS_CERTIFICATE` and `COLLECTION_TLS_PRIVATE_KEY` settings. The certificate SAN must contain the DNS name clients use (for Compose, `collection-service`) and the client must verify that name. Never disable hostname verification.

Starter traffic is disabled by default. Setting `COLLECTION_STARTER_ENABLED=true` requires valid Player, token issuer and JWKS leaf pins at startup. The stock backend Compose overlay keeps starter traffic disabled and requires `COLLECTION_JWKS_TLS_CERTIFICATE_SHA256` for authenticated Collection routes. Set `COLLECTION_PLAYER_TLS_CERTIFICATE_SHA256` for Player-backed identity lookups. See `docs/collection-service/starter-provider-tls.md` for all settings and rotation steps.

### Local TLS setup

From the repository root, generate a fresh 90-day self-signed certificate for `collection-service`, `localhost` and `127.0.0.1` with OpenSSL. The script refuses to reuse an output directory.

```sh
sh services/collection-service/scripts/generate-tls.sh "$HOME/collection-tls"
```

Use the public `collection.pem` as a trust anchor for local clients. For the stock Compose overlay set `COLLECTION_TLS_CERTIFICATE_FILE` and `COLLECTION_TLS_PRIVATE_KEY_FILE` to the absolute paths of `collection.pem` and `collection.key`. On Linux grant UID 10001 read access to these two files, for example with `setfacl -m u:10001:r "$HOME/collection-tls/collection."{pem,key}` in Bash. Keep the unencrypted private key private. Rotate the certificate and client trust before expiry.

Alternatively activate `SPRING_PROFILES_ACTIVE=pkcs12`, mount `collection.p12` read-only at `/run/secrets/collection.p12` or set `COLLECTION_TLS_KEYSTORE` to a file URI. Mount `collection.password` as `/run/config/COLLECTION_TLS_KEYSTORE_PASSWORD` with `SPRING_CONFIG_IMPORT=configtree:/run/config/` or inject `COLLECTION_TLS_KEYSTORE_PASSWORD` from the secret manager. The server permits TLS 1.2 and 1.3. Never commit generated files.

### Deployment and data handling

From the repository root, copy [`.env.example`](../../.env.example) to `.env` and [`.env.backend.example`](../../.env.backend.example) to `.env.backend` if the local files do not exist. Replace placeholders with separate random credentials, TLS paths and identity settings before startup. Compose resolves required variables for the whole configuration even when starting only Collection.

```sh
docker compose --env-file .env --env-file .env.backend -f compose.yaml -f compose.backend.yaml config --quiet
docker compose --env-file .env --env-file .env.backend -f compose.yaml -f compose.backend.yaml up --build -d collection-service
docker compose --env-file .env --env-file .env.backend -f compose.yaml -f compose.backend.yaml ps -a
```

Expect `collection-postgres` and `collection-service` to become healthy and `collection-migrator` to exit with code 0. Start Player and the identity provider in the combined deployment before exercising personal routes.

Both `backend` and `collection-data` are internal Docker networks. Only Collection, its migrator and PostgreSQL share `collection-data`. The gateway and the trusted identity provider (or controlled HTTPS egress proxy) must be reachable on `backend`. An external JWKS hostname alone will fail on an isolated network. Use an internal DNS name covered by the certificate and supply the issuing CA in the JVM trust store. The stock overlay publishes no Collection ports. The smoke harness adds a temporary probe network and loopback ports for tests only.

PostgreSQL bootstraps distinct admin, migrator and runtime roles. Only the migrator owns the schema. V11 restricts team updates to editable fields and versions. Membership changes use insert/delete. Direct Bond updates and receipt changes are denied. Keep database passwords, OAuth client credentials, JWTs and TLS keys out of logs, images and source control. Use a secret manager and encrypted storage for database volumes and backups. The default local PostgreSQL connection uses the isolated Docker network without database TLS.

Collection stores gameplay data, pseudonymous UUIDs and user-supplied names. It has no password, token, payment or private-key columns. Names can still contain personal information. No field-level encryption is applied. Restrict access to names and linked gameplay records and avoid including personal data in names.

### HTTP protections

Only GET health is anonymous. The route and method allowlist rejects unlisted operations. The decoder verifies the signature against the pinned JWKS, issuer, audience, timestamps and subject. Browser routes reject tokens bearing the configured internal audience. OAuth scopes map to `SCOPE_*`, and Keycloak realm and Collection client roles map to `ROLE_*`. Roles cannot satisfy an internal scope check.

The JSON body limit is 16 KiB including chunked requests. Larger bodies return 413. Unknown and duplicate fields, trailing JSON values, malformed UUIDs, control characters and unsafe names are rejected. Display names use NFC normalization. Render user-facing strings as text. Responses omit stack traces and exception details.

## Bruno CLI

The [API test guide](../../docs/tests/collection-service/README.md) includes a disposable Maven run, a Postman export, test credentials setup and Locust task candidates. The suite grants monsters and settles an encounter. Use fresh test players and an isolated database for each run.

With Bruno CLI 4.4.0 installed, copy `bruno/environments/example.bru` from the test directory outside the repository. Fill in the URLs, raw tokens and IDs as described in the guide. From the repository root, run the requests in order

```sh
cd docs/tests/collection-service/bruno
bru run --env-file /secure/local.bru --cacert /secure/test-ca.pem
```

Only `public_url` may point to a gateway. Keep `direct_url` on the private Collection HTTPS address for all internal requests.
