# Player–Collection integration tests

PR #14 now builds on main `0f59265`, which contains reward settlement, onboarding and the corrected Collection foundation. The additive merge preserves the original integration commits. No production Collection or Player security code is changed.

## Run the component and recovery suites

Use JDK 21, Docker and Node/Newman for the existing HTTPS collections. From the repository root:

```sh
(cd services/player-service && ./mvnw -B clean verify spotbugs:check)
(cd services/collection-service && sh ./mvnw -B clean verify spotbugs:check)
cd services/player-service
./mvnw -B -Dtest=PlayerCollectionIntegrationTests \
  -Dplayer.collection.integration=true -Dsurefire.reportNameSuffix=integration test
./mvnw -B -Dtest=PlayerLiveComponentTests,PlayerRewardLiveTests,PlayerOnboardingLiveTests \
  -Dplayer.live=true -Dplayer.reward.live=true -Dplayer.onboarding.live=true \
  -Dplayer.newman=/absolute/path/to/newman -Dsurefire.reportNameSuffix=live test
```

The four controlled-provider scenarios exercise Player's actual application, signed JWTs, verified HTTPS, separate PostgreSQL databases and restricted accounts. They cover provisioning without grants, Charter selection, fixed starters at Bond 1, concurrent grants, permanent replay, immutable receipts, source verification, player isolation, lost acknowledgements, corrupt receipts and process/database restarts. A passing controlled test does not establish that Collection implements the protocol.

## Run the actual Collection provider

Package Collection through its component command above, then from the repository root:

```sh
provider_jar=$(realpath services/collection-service/target/collection-service-0.0.1-SNAPSHOT.jar)
cd services/player-service
./mvnw -B -Dtest=CollectionProviderContractTests \
  -Dcollection.provider.contract=true -Dcollection.provider.jar="$provider_jar" \
  -Dsurefire.reportNameSuffix=provider test
```

The harness configures Collection's PEM certificate/private-key inputs, trusts the generated identity certificate and retains hostname verification. Catalogue requests use `limit=100`. No application endpoint or authorization policy is replaced by a mock in these checks.

Current outcomes on the Collection foundation:

| Check | Expected current result |
| --- | --- |
| Authenticated catalogue contains the three starters | Pass |
| Ordinary user cannot use the removed legacy grant route; no grant persists | Pass |
| Canonical starter PUT commits and replays an immutable receipt | Fail: 403 instead of first-grant 201 |

The canonical failure is retained. Atomic allocation, permanent deduplication, immutable real receipts and subsequent real-provider restart scenarios remain blocked until Younes implements the [consumer contract](../../../docs/api/collection-starter-consumer.openapi.yaml).

## Dedicated Compose environment

This test topology uses real Player and Collection executables, separate PostgreSQL databases and migration jobs, restricted runtime credentials and a test-only identity service. Database TCP connections require TLS/SCRAM with `sslmode=verify-full`. Runtime containers run as UID 10001 with read-only filesystems and dropped capabilities. Certificate and credential mounts are read-only; database ports are not published, and application ports bind to loopback.

`prepare.py` requires OpenSSL and keytool. It creates two-day self-signed server certificates, explicit trust stores, random database credentials and five-minute signed tokens under ignored `.local/`. The identity signing key stays outside the identity container. Collection consumes `/tls/server.pem` and `/tls/server.key`; Player retains its PKCS12 setup. Preserve existing credentials with their database volumes. The script refuses to overwrite an environment; `--refresh-tokens` changes tokens in place.

Build both JARs using the commands above, then:

```sh
fixture=tests/integration/player-collection
mkdir -p "$fixture/.local"
cp services/player-service/target/player-service-0.0.1-SNAPSHOT.jar "$fixture/.local/player.jar"
cp services/collection-service/target/collection-service-0.0.1-SNAPSHOT.jar "$fixture/.local/collection.jar"
python3 "$fixture/prepare.py"
cd "$fixture"
docker compose --env-file .local/compose.env config -q
python3 -m unittest -v test_configuration.py
docker compose --env-file .local/compose.env build player-migrate collection-migrate
docker compose --env-file .local/compose.env up -d
python3 verify_foundation.py
python3 prepare.py --refresh-tokens
python3 run_compose.py --foundation-smoke
python3 run_compose.py
```

For database/identity-only verification, start `identity player-db collection-db` instead of the complete stack. The smoke verifies Collection health/catalogue, authenticated Player provisioning, Charter and onboarding acknowledgement; it does not certify starter allocation. Player has no health endpoint. The strict runner fails at the missing canonical grant, then exercises receipt binding, concurrent replay and restart persistence when that protocol exists. Refresh tokens before running it. Use generated `.local/peers.pem` for manual HTTPS requests; no insecure client flags are needed.

`docker compose down` preserves test volumes; `down -v` discards only this project's disposable data. Allow sufficient disk for the two runtime images and databases; successful host-JVM tests or configuration parsing do not establish a complete Compose application run.

## CI and handoff

CI tests the current checkout's Collection module and records its commit; it no longer silently falls back to PR #13. Jobs remain independent: Player regression, Collection components/SpotBugs/dependency scan, durable controlled recovery, and Compose database/identity security. A real-provider matrix reports catalogue/security separately while preserving the original complete **Real Collection security and starter contract** job and all three assertions. Matrix failure does not cancel the other entry. No failures are converted into success, and no existing security gate is removed. The complete contract job remains red until the provider exists; it is a release gate for real onboarding.

The workflow runs for relevant PR changes, retarget events, main pushes and manual dispatch. Frontend-only changes do not trigger the integration workflow. Required-check policy must continue to enforce the project's security gates; this PR does not change branch protection.

See the [Younes handoff](../../../docs/player-service/collection-integration-handoff.md) for the exact request, immutable receipt, service authorization and retry requirements. Historical reports dated November 12 describe the older foundation, not the current acceptance result. Private learning notes and generated credentials stay outside Git.

## Local reconciliation verification — 2026-11-17

Player regression: 117 tests, no failures/errors, ten opt-in skips; Collection: 28 tests passed; both SpotBugs checks found zero issues. All three enabled HTTPS suites and all four durable recovery scenarios passed. Eleven Python configuration checks, all three OpenAPI contracts, workflow parity and both Compose configurations passed. Live Compose database/identity verification passed TLS trust/hostname checks, plaintext rejection and runtime DDL denial.

The full application image build exceeded this workspace's disk capacity and was not certified. Generated build data was cleaned up; an affected HTTPS run passed on rerun. A Docker host-port collision interrupted one recovery run; fresh-container verification passed all four scenarios. Real-provider acceptance ran all three tests: catalogue and legacy-route denial passed; canonical starter PUT failed with 403 instead of 201. No failing assertion was removed or skipped. Hosted results are recorded on the PR separately.
