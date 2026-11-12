# Player–Collection integration preparation

This branch tests the Player implementation from PR #12, including reward settlement from #9. It also contains the independent readiness checks from `d2b45da`. It does not change Collection application code. PR #11 is preparation already included in #12; merging both would duplicate that work.

## Controlled provider tests

Requirements: JDK 21 (including keytool), Docker, Maven wrapper access and approximately 3 GB free for disposable containers. From `services/player-service`:

```sh
./mvnw -B clean verify spotbugs:check
./mvnw -B -Dtest=PlayerCollectionIntegrationTests \
  -Dplayer.collection.integration=true -Dsurefire.reportNameSuffix=integration test
```

The opt-in suite starts the real Player Spring application, an HTTPS JWKS identity fixture and a controlled Collection HTTPS provider. Each service has a separate PostgreSQL container and runtime account. The provider stores grants and ownership in its own database; its runtime account cannot update receipts. All HTTP clients verify trusted certificates and hostnames. Player's production client also pins the provider leaf certificate. JWTs are signed, short-lived and checked for issuer, subject, client, audience and scope. No trust-all manager or authorization bypass is used.

The suite provisions players over HTTPS, selects a Charter, checks that provisioning alone creates no Collection state, allocates the fixed three species at Bond 1, sends twelve concurrent provider requests, compares immutable receipts, rejects changed grant identities and checks player isolation. It drops acknowledgements after committing, stops/restarts the provider listener, corrupts a receipt and verifies recovery. It restarts both PostgreSQL containers and the Player application, then checks persisted grants and READY state. Runtime receipt updates are denied. Docker may allocate new host ports after restart; the harness rediscovers them.

The test invokes Player's actual retry operation and advances only its disposable retry clock through the migration account. Worker scheduling and the provider listener restart are controlled by the test. This is not a Collection JVM/process-crash test. The host test harness uses ordinary Testcontainers JDBC connections; the separate Compose topology below requires database TLS too.

Existing `CollectionStarterHttpsTests`, `PlayerOnboardingControllerTests`, `PlayerOnboardingPersistenceTests` and `OnboardingRewardMigrationOrderTests` cover certificate/hostname failures, authentication, concurrent claims, retry leases and both migration orders. The existing opt-in Newman suites still cover registration, reward settlement and onboarding over HTTPS.

## Unmodified Collection acceptance

Archive the reviewed Collection revision without changing its worktree:

```sh
tests/integration/player-collection/stage-collection.sh /path/to/repository 3191c5b1d5a4ed1f8bcad273e4e63d414687d576
cd tests/integration/player-collection/.local/collection-source/services/collection-service
sh ./mvnw -B clean verify
sh ./mvnw -B compile spotbugs:check
```

Collection component acceptance is independent of Player. A failing component suite must remain a failing check. To launch the unchanged artifact for separate contract checks, package with `sh ./mvnw -B -DskipTests package`; this does **not** establish component acceptance. Then, from `services/player-service`:

```sh
./mvnw -B -Dtest=CollectionProviderContractTests \
  -Dcollection.provider.contract=true \
  -Dcollection.provider.jar=/absolute/path/to/collection-service-0.0.1-SNAPSHOT.jar \
  -Dsurefire.reportNameSuffix=provider test
```

These checks use the actual Collection executable, its own Flyway migration command, separate database roles, signed JWTs and configured Spring HTTPS. The catalogue check can already pass. The canonical starter allocation and rejection of ordinary-user calls to the legacy internal grant route are acceptance tests that must fail on the reviewed foundation. Missing endpoints produce failures, not skipped or successful integration results. Subsequent starter scenarios remain blocked for the real provider until that first contract is implemented.

## Compose topology

This is isolated test infrastructure, not a production deployment. It runs actual Player and Collection executables, two PostgreSQL servers, separate migration jobs and a test-only HTTPS JWKS server. Applications run as UID 10001 with read-only filesystems, dropped capabilities and no Docker socket. Database network connections require TLS and SCRAM. Runtime containers receive only their own runtime password. Databases are not published; application ports bind to loopback with Docker-assigned ports.

Allow at least 6 GB free for the full Compose topology on a VFS Docker storage driver. After staging Collection, build both JARs. From the repository root:

```sh
services/player-service/mvnw -f services/player-service/pom.xml -B -DskipTests package
cp services/player-service/target/player-service-0.0.1-SNAPSHOT.jar tests/integration/player-collection/.local/player.jar
cp tests/integration/player-collection/.local/collection-source/services/collection-service/target/collection-service-0.0.1-SNAPSHOT.jar tests/integration/player-collection/.local/collection.jar
python3 tests/integration/player-collection/prepare.py
```

`prepare.py` requires OpenSSL and keytool. It creates two-day self-signed server certificates, a truststore of explicit peer leaves, random database passwords and five-minute signed tokens in ignored `.local/`. It preserves an existing generated environment. Only public JWKS and identity TLS material are mounted into the identity service; its signing key stays with the test operator. Never copy `.local/` into Git or uploaded artifacts.

```sh
cd tests/integration/player-collection
docker compose --env-file .local/compose.env config -q
python3 -m unittest -v test_configuration.py
docker compose --env-file .local/compose.env build player-migrate collection-migrate
docker compose --env-file .local/compose.env up -d
python3 verify_foundation.py
docker compose --env-file .local/compose.env ps -a
docker compose --env-file .local/compose.env port player 8443
docker compose --env-file .local/compose.env port collection 8443
python3 prepare.py --refresh-tokens
python3 run_compose.py --foundation-smoke
python3 run_compose.py
```

The foundation smoke checks health, catalogue and the onboarding acknowledgement; it does not certify a grant. The strict Compose runner fails on missing canonical starter support, and subsequently tests replay, concurrency, changed intents and process/database restarts when that support exists.

Refresh writes credentials in place so Player's mounted token file remains valid. It does not restart services or recreate databases. For manual HTTPS requests use `.local/peers.pem`, the generated bearer token and `https://127.0.0.1:<published-port>`. Neither `curl -k` nor Newman `--insecure` is needed. `POST /api/v1/players/me`, select the Charter, then `POST /api/v1/players/me/onboarding` with only `rulesVersion: v1.0` and an Idempotency-Key. Against the current Collection head, Player must remain PENDING. A healthy container does not mean starter integration passes.

`docker compose restart collection` exercises a real provider process restart. Restart either database and verify the same receipt once the real provider implements it. `docker compose down` preserves database volumes. Use `down -v` only to discard this project's test data. Generated credentials must stay consistent with existing volumes.

## Collection hand-off

The concise [Collection handoff](../../../docs/player-service/collection-integration-handoff.md) includes the reproducible security failure and acceptance commands. The authoritative consumer contract is [collection-starter-consumer.openapi.yaml](../../../docs/api/collection-starter-consumer.openapi.yaml). The detailed foundation review is [collection-readiness-2026-11-12.md](../../../docs/player-service/collection-readiness-2026-11-12.md).

| Requirement | Reviewed Collection foundation | Test coverage |
| --- | --- | --- |
| Approved starter species in catalogue | Present | Real provider catalogue check |
| Atomic fixed three-species grant, Bond 1 | Missing; legacy grants one arbitrary species at Bond 0 | Controlled provider; real acceptance fails |
| Permanent per-player idempotency | Missing; legacy sourceReference is insufficient | Controlled concurrent/replay checks; real scenarios blocked |
| Canonical authenticated PUT and source verification | Missing; actual legacy route bypasses the intended internal matcher | Real security/endpoint checks fail; strict controlled fixture |
| Immutable receipt and authenticated replay | Missing | Controlled database/replay checks; real scenarios blocked |
| Lost acknowledgement/retry/restarts | No starter protocol | Controlled recovery and database restarts; real provider process scenarios blocked |
| Player isolation and correct audience/scope | Incompatible at legacy grant route; player_id identity decision unresolved | Real unauthorized-grant check; controlled negative JWT checks |
| Verified HTTPS | Spring HTTPS can be configured externally; production deployment still pending | Both executable fixtures and Compose require HTTPS |

Younes needs `PUT /internal/v1/players/{playerId}/starter-grant` accepting exactly `grantId`, `rulesVersion` and `starterPolicyDigest`. Require the configured Player client/subject, Collection public and internal audiences and `collection:starter-grant:write`. Verify a fresh intent using Player's authenticated onboarding source, then commit exactly Mossgrum, Quillwick and Glimmoth at Bond 1 with the receipt in one transaction. Store permanent per-player deduplication and immutable receipt fields; return 201 initially, 200 with the same receipt on replay, 409 for a changed intent. Replay must work without recontacting unavailable dependencies. Do not add a separate receipt endpoint by assumption: replayed PUT is the agreed lookup. Prevent generic grants from bypassing starter invariants. Fix the actual legacy route authorization before exposing it.

Reward settlement still requires its signed per-player service claim; the identity-policy Q7 decision remains a deployment dependency. The tests preserve that requirement and do not establish real identity-provider readiness.

Player's source requires Collection's configured client/subject, Player public/internal audiences and `player:onboarding:read`. No cross-service database access is allowed. Collection's future outbound source-client configuration is deliberately not invented in this Compose file.

## CI and merge readiness

The workflow has independent Collection component (including OpenAPI, SpotBugs and dependency scanning), controlled-provider recovery, Compose foundation and real-provider acceptance jobs, without `continue-on-error`. If this checkout contains Collection, it tests that version; otherwise it explicitly tests the recorded foundation revision (or a workflow_dispatch revision). Collection jobs record their selected source. Compose foundation failures cannot prevent the real-provider job from running. Updating the pinned revision is required to evaluate a subsequent Collection head. Hosted results are recorded in the integration PR; local results alone do not establish GitHub Actions acceptance.

Merge #9 before #12; refresh #12's base after #9 merges. Do not merge #11 alongside #12. A corrected Collection foundation can be reviewed independently. This test branch depends on #12. Real integration acceptance follows the Collection starter implementation, the agreed identity policy and certificate deployment; passing mock tests alone cannot authorize that milestone.

## Initial local verification — 2026-11-12 (before publication)

- All eight open PR heads (#5–#9, #11–#13) and their reviews/Actions were rechecked. No heads changed; no duplicate GitHub review was submitted. #5 retains its unresolved identity gate, #6/#7/#8 retain approvals, and #13 retains REQUEST_CHANGES. Author PRs #9/#11/#12 were not self-approved. All reported hosted runs are green, but #13's run 43110692707 executes Player checks only.
- Base: `d2b45da` over #12 `358ee40`, including unchanged #9 `2d214d8`; main remains `f1469a8`. Existing branches and the dirty compatibility scratch worktree were preserved.
- Player `clean verify spotbugs:check`: 103 tests, no failures/errors, 10 opt-in skips; zero SpotBugs findings. Separately, all four new durable mock scenarios and all three existing HTTPS/Newman suites passed. The opt-in provider suite ran three checks: catalogue passed, canonical starter PUT failed with 403, and ordinary-user legacy grant rejection failed because the application returned 200.
- Unmodified Collection component verification: 15 tests, one existing repository-constraint failure, no errors. Separate packaging and SpotBugs passed with zero findings; packaging skipped tests only to produce the executable for acceptance checks.
- Five existing Python configuration tests and five new integration configuration/signature tests passed. Player, consumer and reviewed Collection OpenAPI validation passed. Workflow YAML, read-only permissions, independent jobs, shell/Python syntax and documentation parity were checked.
- Both integration runtime images built. Live Compose foundation checks passed for both databases: verified TLS/hostname, correct runtime account, denied plaintext, rejected wrong hostname and denied runtime DDL. The identity JWKS passed with its trusted leaf and failed with an untrusted certificate. Disposable containers/volumes were removed afterward.
- The complete Compose application topology and its strict `run_compose.py` scenarios were not executed: this workspace has about 2 GB free before image builds, insufficient for the full VFS-based topology. Only generated images/build cache were removed to complete the foundation checks. The host-JVM/real-PostgreSQL acceptance and controlled recovery results above are separate evidence. Real lost-acknowledgement and provider-process restart scenarios remain blocked by the missing starter protocol.
- No changes were pushed, published, merged or made to Collection application code. Private learning notes remain outside Git. The new workflow and dependency scan have not run on hosted CI.
