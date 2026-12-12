# Collection API tests

The [Bruno collection](bruno/) and [Postman v2.1 export](collection-service.postman_collection.json) run the same 60 requests in order. Each public and internal operation in [OpenAPI](../../openapi/collection-service.yaml) has a success case and an error case. Tests check status and content, including the SVG image, empty 204 response and structured errors.

**Use disposable data.** The run creates a starter receipt, grants a fourth monster, updates Bond and persists a snapshot and capture receipt. It deletes its team. Use a fresh player A for each run, including when switching runners.

## Run both formats locally

From the repository root with Java 21, Maven, Docker, Node.js and npm available, run in a POSIX shell

```sh
tools_dir=$(mktemp -d)
npm install --prefix "$tools_dir" --no-fund --no-audit @usebruno/cli@4.4.0 newman@6.2.3
export COLLECTION_CLI_NODE_MODULES="$tools_dir/node_modules"
cd services/collection-service
mvn -B -Dtest=CollectionCliIT test
```

This opt-in test starts Collection on loopback HTTPS with PostgreSQL via Testcontainers and creates separate test identities for each CLI. It generates short-lived signed tokens, a pinned test JWKS endpoint and temporary trust material. It stubs Player state lookup and onboarding. It exercises Collection directly and does not check gateway routing, Keycloak issuance or live Player responses. The regular Maven suite needs no Node installation.

## Run against an isolated deployment

Use the default v1.0 seeds and rules, an empty collection for A and two distinct players with existing Player state. A must have committed onboarding intent and a selected Charter matching the grant. Pause automatic starter delivery so the suite can assert the initial 201. Only the test instance needs starter traffic enabled and the [required pins and callers](../../../services/collection-service/README.md#starter-provisioning). Leave deployment defaults disabled.

Copy [example.bru](bruno/environments/example.bru) outside the repository. Supply raw JWTs without the Bearer prefix. Keep tokens out of version control and shell history.

| Variable | Value |
| --- | --- |
| `public_url` | HTTPS origin of Collection or a gateway forwarding the public paths unchanged, without a trailing slash. The gateway must preserve status and error bodies for the same assertions to pass. |
| `direct_url` | Private HTTPS origin of Collection. All `/internal` requests go here. Never expose them through the gateway. |
| `player_a_token`, `player_b_token` | Browser tokens for different subjects, each with Collection and Player audiences. B attempts to list, read and modify A's resources. |
| `player_id`, `grant_id` | A's canonical Player UUID and the UUID from A's onboarding intent. |
| `starter_token` | Configured Player starter caller with `collection:starter-grant:write`. |
| `service_token` | Configured Encounter caller with signed `player_id` for A and scopes `collection:team-snapshot:read`, `collection:monster-grant:write` and `collection:capture:write`. Include the legacy grant scope only for this isolated test client. |
| `receipt_token` | Configured Player receipt verifier with `collection:capture:read`. |
| `encounter_id`, `result_seq`, `result_digest` | Fresh encounter UUID, first sequence `1` and a stable synthetic result digest for replay. |
| `policy_digest`, `starter_policy_digest` | Match the configured Encounter policy and Player onboarding policy. Defaults match the test fixtures. |

Service tokens must match the configured client and subject and carry both Collection and internal audiences. Use a CA bundle that covers both origins. The suite saves the cursor, monster IDs, team ID, versions and receipts during the run. Keep the original order and run sequentially.

From this directory with Bruno CLI on PATH

```sh
cd bruno
bru run --env-file /secure/local.bru --cacert /secure/test-ca.pem
```

For Postman, import the JSON export and set the same variables in a private environment. For Newman, export that environment to a protected file with the same keys and run from this directory

```sh
newman run collection-service.postman_collection.json -e /secure/local.json --ssl-extra-ca-certs /secure/test-ca.pem
```

## Maintain the requests

Edit `generate.mjs`, then run `node generate.mjs` here to update both formats. Run `node generate.mjs --check` to check the files and method/path coverage against OpenAPI without writing files. Both commands use only Node built-ins.

## Locust candidates for the gateway owner

Use a distinct seeded player per virtual user, refresh browser tokens before expiry and group dynamic paths by the templates below. Keep all traffic on the public gateway. The weights are suggested relative frequencies.

| Weight | Task | Checks |
| ---: | --- | --- |
| 5 | `GET /api/v1/species?limit=5` | Check 200 and follow a returned cursor once. Check for repeated species across pages. |
| 2 | `GET /api/v1/species/{id}` and `GET /api/v1/species/{id}/image` | Sample an ID from the catalogue. Check the ID and SVG content type. |
| 5 | `GET /api/v1/collection` | Check 200 and cache this player's monster IDs. |
| 2 | `GET /api/v1/collection/{monsterId}` | Check the selected ID and Bond range. |
| 2 | `GET /api/v1/teams` and `GET /api/v1/teams/{teamId}` | Read a saved team and confirm member order. |
| 1 | `POST /api/v1/teams`, `PUT /api/v1/teams/{teamId}`, then `DELETE /api/v1/teams/{teamId}` | Create a uniquely named team with two distinct owned IDs, reorder them and verify the version increases. Clean up the created team in a finally block to avoid team limits. |
