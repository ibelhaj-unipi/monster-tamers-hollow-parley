# Collection integration handoff

Baseline: main `0f59265`, including Collection fixes from #15/#16 and Player onboarding from #12. Historical findings remain in the [#13 review](https://github.com/ibelhaj-unipi/monster-tamers-hollow-parley/pull/13#pullrequestreview-5872389382) and [#15 review](https://github.com/ibelhaj-unipi/monster-tamers-hollow-parley/pull/15#pullrequestreview-5889936968); no duplicate comment is needed.

## Current foundation

The legacy grant controller was removed and both internal namespaces are denied. The real signed-user probe now verifies rejection without a persisted grant. Collection's component tests cover the corrected uniqueness, Bond bounds, foreign-owner team constraints, populated V2 upgrade and 30-second JWT policy. These corrections do not implement starter allocation.

The remaining real-provider failure is `approvedCanonicalGrantReturnsVerifiableImmutableReceipt`: an authenticated canonical starter PUT returns **403**, where the first committed grant must return **201**. Catalogue and legacy-route denial are independent passing checks. The suite launches the actual in-tree Collection artifact with generated PEM inputs, trusted HTTPS and separate databases.

## Starter contract

Implement `PUT /internal/v1/players/{playerId}/starter-grant` over HTTPS, with no caller-selected species or allocation results:

```json
{
  "grantId": "10000000-0000-4000-8000-000000000001",
  "rulesVersion": "v1.0",
  "starterPolicyDigest": "74b5c2155886f520e9dd24b5ae1dba9681386d521d46425f961a0ebfc5d7c586"
}
```

The [consumer OpenAPI](../api/collection-starter-consumer.openapi.yaml) defines the exact fields and response codes. Require a valid signed JWT with expected issuer, required exp/iat with 30-second timestamp tolerance, configured Player `azp` and `sub`, Collection public **and** internal audiences, and `collection:starter-grant:write`. Ordinary-user credentials, wrong audiences/scopes and invalid certificates must fail before any effect. Do not downgrade to `collection.internal` or a public token to make the test pass.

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

Use JDK 21, Docker and the Collection source in this checkout; no teammate branch checkout or historical provider fallback is needed:

```sh
cd services/collection-service
sh ./mvnw -B clean verify spotbugs:check
provider_jar=$(realpath target/collection-service-0.0.1-SNAPSHOT.jar)
cd ../player-service
./mvnw -B -Dtest=CollectionProviderContractTests \
  -Dcollection.provider.contract=true -Dcollection.provider.jar="$provider_jar" \
  -Dsurefire.reportNameSuffix=provider test
./mvnw -B -Dtest=PlayerCollectionIntegrationTests \
  -Dplayer.collection.integration=true -Dsurefire.reportNameSuffix=integration test
```

The first suite must remain failing until the real canonical starter protocol exists. The second uses a controlled provider for recovery and does not certify Collection readiness. CI separately reports real catalogue/security checks and retains the complete real-provider suite, without `continue-on-error` or skipped security assertions. Collection components, Player regression, controlled recovery and Compose foundation have independent jobs.

The [integration run guide](../../tests/integration/player-collection/README.md#dedicated-compose-environment) covers the full Compose topology and strict `run_compose.py` acceptance, including concurrent replay and process/database restarts. Supply Collection's eventual authenticated source-client configuration after its contract is implemented; no such production settings are invented here. CI records the checked-out commit and tests its in-tree Collection module.
