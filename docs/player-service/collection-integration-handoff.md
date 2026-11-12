# Collection integration handoff

Reviewed provider: PR #13 at `3191c5b1d5a4ed1f8bcad273e4e63d414687d576`. The [existing requested-changes review](https://github.com/ibelhaj-unipi/monster-tamers-hollow-parley/pull/13#pullrequestreview-5872389382) contains the foundation findings; no duplicate PR comment is needed.

## Fix before integration

`CollectionController` resolves the grant under `/api/v1/internal/**`, but the security matcher protects `/internal/**`. A signed ordinary-user JWT with the Collection public audience, no internal scope and no `player_id` can POST `/api/v1/internal/players/{anotherPlayerId}/monsters` with `speciesId` and `sourceReference`. The real-provider test `ordinaryPlayerCannotCallLegacyInternalGrantRoute` reproduces HTTP 200; it requires 401/403, or 404 if the unsafe route is removed, and no persisted grant. Move or disable unsafe effect routes and enforce service identity, operation scope, recipient audiences and HTTPS on the actual enabled paths. Retain player isolation.

`CollectionRepositoryConstraintTests.rejectsDuplicateMonsterOrPositionInOneTeamAndMissingForeignKeys` fails at line 155: `saveAndFlush` with the same composite identity merges an existing row, so no duplicate-insert exception occurs. Test a real duplicate insertion and keep the database constraint assertion. The submitted suite reports 15 tests, one failure. The existing review also covers ownership uniqueness, Bond bounds, team rules, catalogue fields and API mismatches.

## Starter contract

Implement `PUT /internal/v1/players/{playerId}/starter-grant` over HTTPS, with no caller-selected species or allocation results:

```json
{
  "grantId": "10000000-0000-4000-8000-000000000001",
  "rulesVersion": "v1.0",
  "starterPolicyDigest": "74b5c2155886f520e9dd24b5ae1dba9681386d521d46425f961a0ebfc5d7c586"
}
```

The [consumer OpenAPI](../api/collection-starter-consumer.openapi.yaml) defines the exact fields and response codes. Require a valid signed JWT with expected issuer, exp/iat, configured Player `azp` and `sub`, Collection public **and** internal audiences, and `collection:starter-grant:write`. Ordinary-user credentials, wrong audiences/scopes and invalid certificates must fail before any effect. Do not downgrade to `collection.internal` or a public token to make the test pass.

Before a fresh allocation, authenticate to `GET /internal/v1/players/{playerId}/onboarding` on Player. Use Collection's configured client/subject, Player public and internal audiences, and `player:onboarding:read`. Verify the returned player, grant ID, rules and digest, plus Charter-selected/requested prerequisites. Do not query Player's database or assume ordinary login JWTs contain the canonical player UUID.

In one Collection-owned transaction, allocate Mossgrum, Quillwick and Glimmoth at initial Bond 1 and persist the immutable receipt. Serialize competing requests and enforce permanent per-player deduplication in the database. A new HTTP key, grant ID or policy must never create a second starter allocation. Conflicting intents return 409 without effects; retries must not increase Bonds. Generic grant routes must not bypass these invariants.

Return 201 for the first committed grant and 200 for authenticated replay of the same intent:

```json
{
  "receiptId": "10000000-0000-4000-8000-000000000002",
  "playerId": "10000000-0000-4000-8000-000000000003",
  "grantId": "10000000-0000-4000-8000-000000000001",
  "rulesVersion": "v1.0",
  "starterPolicyDigest": "74b5c2155886f520e9dd24b5ae1dba9681386d521d46425f961a0ebfc5d7c586",
  "starters": [
    {"species": "Mossgrum", "initialBond": 1},
    {"species": "Quillwick", "initialBond": 1},
    {"species": "Glimmoth", "initialBond": 1}
  ],
  "collectionVersion": "<provider catalogue version>",
  "committedAt": "2026-11-12T12:00:00Z"
}
```

Keep all receipt fields unchanged after subsequent gameplay or Bond growth. Replayed PUT is the agreed authenticated historical lookup; no separate GET endpoint is assumed. Read durable replay state before mutable rules validation or source calls, so a lost acknowledgement remains recoverable while Player is unavailable. Preserve grants and receipts across Collection/database restarts. If verification or Collection is unavailable, Player stays PENDING; only a verified committed receipt permits READY.

## Run acceptance

From the integration branch, with JDK 21 and Docker, archive Collection without changing its worktree:

```sh
git fetch origin Collection-Service
tests/integration/player-collection/stage-collection.sh . origin/Collection-Service
cd tests/integration/player-collection/.local/collection-source/services/collection-service
sh ./mvnw -B clean verify
sh ./mvnw -B compile spotbugs:check
```

Keep component failures visible. Separately build the executable with `sh ./mvnw -B -DskipTests package`; that packages the provider for acceptance and does not pass its component gate. From `services/player-service`:

```sh
./mvnw -B -Dtest=CollectionProviderContractTests \
  -Dcollection.provider.contract=true \
  -Dcollection.provider.jar=/absolute/path/to/collection-service-0.0.1-SNAPSHOT.jar \
  -Dsurefire.reportNameSuffix=provider test
./mvnw -B -Dtest=PlayerCollectionIntegrationTests \
  -Dplayer.collection.integration=true -Dsurefire.reportNameSuffix=integration test
```

The first suite launches the unchanged Collection executable with real JWT verification, HTTPS and PostgreSQL. On the reviewed head, the catalogue passes and the canonical starter/security checks fail. The second suite uses a durable controlled provider and validates Player recovery; its success does not establish Collection readiness.

The [integration run guide](../../tests/integration/player-collection/README.md#compose-topology) covers the full Compose topology and strict `run_compose.py` acceptance, including concurrent replay and process/database restarts. Supply Collection's eventual authenticated source-client configuration after its contract is implemented; no such production settings are invented here. Refresh the workflow's recorded Collection revision when testing a new provider head. CI keeps Player regression, mock recovery, Collection components, Compose foundation and real-provider failures distinguishable.
