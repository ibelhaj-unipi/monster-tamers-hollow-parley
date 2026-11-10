# Player-local state milestone — 2026-11-10

Scope: IHEB only. Coordinator-approved v1.0 Charter/Standing/Rank definitions; official protected persistence and account-isolation stories US-01/02/03/05. Acceptance criteria below are student-derived. This increment does not complete those stories or final professor compliance.

Architect-Supervisor reviewed and approved before implementation: additive V2 state table; exact nonnegative integer Standing initialized once; derived Rank thresholds 30/120; one-time atomic Charter selection; no client Standing mutation or fabricated cross-service provider. Existing V1 and self-profile contract remain intact. Runtime may update Charter fields only, not Standing.

Positive expectations: durable defaults; existing-player initialization; exact Rank boundaries; three Charters; replay-safe selection and provisioning; concurrent identical/different selections; own state only.
Negative expectations: malformed/unknown Charter and forged owner; missing/invalid/expired/wrong-issuer/audience JWT; blank subject; runtime Standing updates/DDL/deletion denied; replay cannot reset progress. Reward settlement/onboarding completion remain dependent on real provider contracts.

Isolation: dedicated `feat/player-component-verification` worktree based on main `5a8217a`; PR #3 branch is untouched. Coordinator approval annotations copy documentation from PR #3 without modifying that PR. The complete approved source rulebook hash is `4d70d8e1170ff9ea387e28a5bbaff52a437f39ff863455e2f641da72f22e6515`; original draft hash remains `6d75ee96ca0df54eaaced5f5daf5302d938fa08aa636496b424a6dbc08541500`.

The earlier temporary worktree/test logs were absent when this session resumed. Earlier reported live results are not substituted for fresh verification. Current executed checks: five Python Compose configuration tests PASS; `docker compose --env-file .env.example config --quiet` PASS. Maven/live/security/independent QA results will be recorded after execution. No commit, push, PR or teammate approval is implied.

## Fresh verification and environment findings

Fresh isolated Docker bridge probe: PostgreSQL container loopback readiness PASS (exit0); sibling-container readiness probe to the server failed (exit2/no response). DNS resolution and exact host datapath cause were not independently established. Probe resources were disposable and cleaned. No architecture/security workaround was applied.

The live component alternative runs the actual Player JVM on the host over HTTPS with a disposable PostgreSQL container and trusted ephemeral HTTPS JWKS fixture. It executes the unchanged nine-request Postman collection using pinned Newman6.2.1 and an explicit trusted certificate (no insecure option). Fresh execution: nine requests, fourteen assertions, zero failures; opt-in JUnit one test passed. This is not proof of deployed Compose service TLS or real Keycloak integration. A subsequent independent serialized clean run is the authoritative final evidence below.

GitHub read-only verification on 2026-11-10 found PR #3 externally MERGED with its original head `9229eb6b2d13f47908a4f59f4b055076537f81e6`; remote main is `2288a6a9ca3e24a28027ee8f161366b708a957d3`. This task did not merge or modify it. The local feature branch has not been committed, pushed or published. Its starting base precedes that external merge; synchronize with current main under the later Git publication authorization before opening a PR.

Official professor PDF/XLSX remain excluded from publication; source links require the separately supplied local requirement files. The unchanged team-review document is carried from PR #3 for relative-link completeness while this branch still has its earlier base. No private learning files belong to the publication allowlist.

## Final implementation and executed checks

Implemented only in Player: additive V2 `player_state` with existing-profile backfill, nonnegative whole-number Standing default0, nullable one-time Charter and column-scoped runtime UPDATE grants. Standing is mapped to exact BigInteger and returned as a decimal string; Rank is derived at30/120. Self-state GET and strict one-field Charter PUT resolve identity from verified JWT. Charter selection is conditional/atomic; exact selection replays and a different later selection conflicts. Missing/blank JWT subjects are rejected without replacing Boot's decoder validation. V1 and existing POST profile response are unchanged.

No Standing mutation/effect endpoint, Collection client, completed onboarding, teammate implementation or production deployment is fabricated. Those are separate integration milestones. Player cannot currently increase Standing through its API.

Independent serialized `./mvnw -B clean verify spotbugs:check`: PASS — 25 tests total, 24 passed, the opt-in live test skipped once, zero failures/errors; SpotBugs BugInstance0/Error0. PostgreSQL tests cover state defaults/backfill/replay, isolation, concurrent provisioning/Charter selection and runtime permission denials. Signed JWT tests include invalid signature, expiry, wrong issuer/audience and missing/blank subject. Rank tests cover exact thresholds and large integers. Five Python configuration tests, Compose configuration validation, OpenAPI3.1 validation and `git diff --check` PASS. Explicit live opt-in execution is reported separately, rather than treating its default skip as a pass.

## Independent QA verdict

**PASS — bounded Player-local milestone only.** Independent QA reran clean verify/SpotBugs and the explicit live test serially on final sources. The live rerun passed one JUnit test, Newman nine requests/fourteen assertions/zero failures. Original nine-request collection is byte-preserved. Cleanup inspection found no retained fixture directories or JWT-shaped values in captured live output. No source correction was required. Actual PostgreSQL/service concurrency is verified; parallel HTTP concurrency, real Keycloak, production container/TLS deployment and full Compose startup are not verified by these checks. No dependency vulnerability scan or final professor compliance is claimed.

Remaining work: authenticated receipt-verified ordered Standing settlement and safe progression-version ledger; actual Collection starter onboarding provider; service/Gateway TLS deployment; working sibling-container Docker network; separate Git publication authorization. Coordinator gameplay approval is complete and is not a blocker.

### Candidate review file list (not staged or published)

- `docs/backlog/proposed-github-issues.md`
- `docs/gameplay/hollow-parley-rules-v1-proposed.md`
- `docs/gameplay/hollow-parley-specification-draft.md`
- `docs/player-service/verification-2026-11-10.md`
- `docs/requirements-traceability.md`
- `docs/team-review.md`
- `services/player-service/src/main/java/it/unipi/monstertamers/playerservice/player/api/PlayerStateController.java`
- `services/player-service/src/main/java/it/unipi/monstertamers/playerservice/player/api/PlayerStateResponse.java`
- `services/player-service/src/main/java/it/unipi/monstertamers/playerservice/player/application/PlayerStateService.java`
- `services/player-service/src/main/java/it/unipi/monstertamers/playerservice/player/domain/Charter.java`
- `services/player-service/src/main/java/it/unipi/monstertamers/playerservice/player/persistence/PlayerStateRepository.java`
- `services/player-service/src/main/resources/db/migration/V2__create_player_state.sql`
- `services/player-service/src/test/java/it/unipi/monstertamers/playerservice/PlayerLiveComponentTests.java`
- `services/player-service/src/test/java/it/unipi/monstertamers/playerservice/PlayerRankTests.java`
- `tests/collections/README.md`
- `tests/collections/player-service.postman_collection.json`
- `docs/api/player-service.openapi.yaml`
- `docs/team-handover.md`
- `services/player-service/src/main/java/it/unipi/monstertamers/playerservice/player/application/PlayerProfileService.java`
- `services/player-service/src/main/java/it/unipi/monstertamers/playerservice/security/SecurityConfiguration.java`
- `services/player-service/src/test/java/it/unipi/monstertamers/playerservice/PlayerMigrationCommandIntegrationTests.java`
- `services/player-service/src/test/java/it/unipi/monstertamers/playerservice/PlayerPersistenceIntegrationTests.java`
- `services/player-service/src/test/java/it/unipi/monstertamers/playerservice/PlayerProfileControllerTests.java`

## Durable worktree and QA report retention

Reviewed files were copied byte-for-byte (excluding build outputs) to `/workspaces/monster-tamers-player-work` and its Git worktree registration repaired. Branch identity and uncommitted scope are unchanged. The original PR #3 checkout remains untouched.

The following is the independent reviewer’s executed report, retained here so temporary-log removal cannot erase the summary evidence:

# Independent QA-Security — Player local state — 2026-11-10

Verdict: **PASS for the bounded Player-local increment and its executed verification only.** This is Gate A evidence, not Git publication authorization or final professor compliance.

Reviewed finalized sources read-only under `/tmp/hollow-parley-player`; Architect approval preceded implementation. Consulted official PDF using pypdf and the authoritative `Project backlog` worksheet using openpyxl: protected persistent player state US-01/02/03/05, with owner-selected optional US-08 affiliation. Criteria are student-derived. No teammate-owned production service was implemented or changed.

## Independent executed evidence

- `./mvnw -B clean verify spotbugs:check`: BUILD SUCCESS, 25 discovered; 24 executed passed, one opt-in live test skipped, zero failures/errors. Controller11, context1, Rank1, migration2, persistence9. SpotBugs BugInstance0/Error0. Log `/tmp/player-qa-final.log`, finished09:43:30Z.
- Serialized after that build: `./mvnw -B -Dtest=PlayerLiveComponentTests -Dplayer.live=true -Dplayer.newman=/tmp/hp-player-newman/node_modules/.bin/newman test`: BUILD SUCCESS, one executed JUnit test, no skip/failure/error. Original Newman collection actually ran9 requests/14 assertions/zero failures. Log `/tmp/player-qa-live.log`, finished09:44:06Z.
- Five Python Compose configuration tests passed; `docker compose --env-file .env.example config --quiet` passed.
- OpenAPI3.1 validated with isolated openapi-spec-validator0.7.2: passed.
- `git diff --check`: passed.
- Original nine-request collection byte comparison: unchanged. Post-run temporary fixture directories: none. JWT-shaped strings in captured QA live log: none. Candidate23-file publication list scan found no private-key/token patterns, professor PDF/XLSX, private learning path or generated certificate/environment artifact. Pattern scanning is not a guarantee against every possible secret.

The implementation and live agents briefly overlapped earlier Maven runs. Those are not substituted for the authoritative serialized clean verification above, which compiled finalized source and then explicitly executed live tests.

## Source and behavior verification

- V1 unchanged; additive V2 creates keyed/FK player state, initializes Standing0 and backfills preexisting profiles. Migration test exercises V1 data then V2, plus repeat migration.
- Standing is exact whole nonnegative NUMERIC, mapped through BigInteger and decimal-string wire. Rank boundary tests cover0/29/30/119/120/121 and a very large integer; negative helper input is rejected.
- Runtime can initialize default state and update Charter/timestamp columns only; tests deny Standing insert/update, owner mutation, deletion and DDL. Existing profile privilege separation remains covered.
- Selection uses atomic conditional UPDATE where Charter null. Competing different selections against real PostgreSQL have exactly one winner; exact replay remains stable; changed selection conflicts409. Service integration verifies distinct account isolation and seeded Standing120 survives initialization/selection replay.
- JWT decoder issuer/audience/time/signature validation remains Boot-owned; additional null/blank-subject rejection happens before repository calls. Signed invalid/expired/future/wrong-issuer/audience/signature fixtures and body-authorship rejection execute. No frontend reward/Standing input or cross-service grant route exists.
- OpenAPI explicitly describes the implemented partial state shape, no reward mutation, exact Charter enums/statuses and decimal Standing; it does not falsely claim Gateway or production TLS deployment.
- Live harness runs actual SpringApplication on random loopback HTTPS and an ephemeral HTTPS JWKS endpoint with explicit generated-certificate trust. No insecure/trust-all switch. Production initialization SQL/migrator and runtime-role datasource are used against a disposable PostgreSQL container. PostgreSQL effective UID asserted nonzero. Test keys/tokens/environment/reports remain private temp and are cleaned finally; child process timeout is bounded.

## Approval integrity

Exact source rulebook SHA-256 is `4d70d8e1170ff9ea387e28a5bbaff52a437f39ff863455e2f641da72f22e6515`. Approved document records IHEB/date2026-11-10/requested scope and status. Sections3–11 (catalogue, mathematics, protocol, fixtures, traceability/audit) are byte-equal to the owner-approved original. Original draft SHA-256 remains `6d75ee96ca0df54eaaced5f5daf5302d938fa08aa636496b424a6dbc08541500`. Student individual approvals remain unconfirmed. Current documentation removes coordinator approval as implementation blocker while retaining technical dependencies.

## Explicit limits and next integration work

- No Standing mutation/receipt ledger, trusted Collection receipt verification or completed Collection-backed onboarding is implemented. No fake provider is accepted. Player API cannot yet increase Standing.
- Concurrency evidence is real PostgreSQL repository/service integration, not parallel HTTP load testing. The live nine requests exercise provisioning/replay and JWT rejection, not the new state endpoints; new endpoints have signed-token MVC and real PostgreSQL service evidence.
- Host-JVM HTTPS component topology is not Compose deployment, real Keycloak, Gateway, production service TLS or full-system evidence. The separate minimal Docker bridge probe reported server loopback ready and sibling no response; precise DNS/datapath cause remains unconfirmed. No security downgrade is justified.
- Production container effective-user startup, actual independent restore, full API integration/load tests and final professor compliance remain separate acceptance work.
- No commit, push, merge or PR creation was performed by QA. Private Mentor content is excluded from publication.

## Authorized publication re-verification — 2026-11-10

IHEB explicitly authorized this feature-branch commit, push and pull request; merge is not authorized. The branch was fast-forwarded to current remote main `2288a6a9ca3e24a28027ee8f161366b708a957d3`, preserving PR #3. The original draft and team-review document are identical to main and are not part of this commit. The earlier 23-file candidate list above predates synchronization; the exact current allowlist has 21 files below.

Freshly repeated for publication: `./mvnw -B clean verify spotbugs:check` PASS (25 discovered, 24 executed passed, one opt-in live skip, zero failures/errors, SpotBugs0 findings); sequential explicit live test PASS (one JUnit test, Newman9 requests/14 assertions/zero failures); Python configuration5 PASS; OpenAPI3.1 validation PASS; Compose configuration PASS; whitespace check PASS. These are new executions, distinct from earlier milestone reports. The live collection covers existing profile/JWT behavior; new state routes have signed-token MVC and real PostgreSQL service coverage.

Independent publication QA inspected the full candidate, including security-sensitive tests, service scope, original draft and unchanged approved numerical sections. No secrets/private-key/token patterns, generated fixture directories, private learning files, restricted professor binaries or symlinks occur in the allowlist. Synthetic disposable test passwords are fixtures, not real credentials. No distributed reward work was added.

### Exact publication allowlist

- `docs/api/player-service.openapi.yaml`
- `docs/backlog/proposed-github-issues.md`
- `docs/gameplay/hollow-parley-rules-v1-proposed.md`
- `docs/player-service/verification-2026-11-10.md`
- `docs/requirements-traceability.md`
- `docs/team-handover.md`
- `services/player-service/src/main/java/it/unipi/monstertamers/playerservice/player/api/PlayerStateController.java`
- `services/player-service/src/main/java/it/unipi/monstertamers/playerservice/player/api/PlayerStateResponse.java`
- `services/player-service/src/main/java/it/unipi/monstertamers/playerservice/player/application/PlayerProfileService.java`
- `services/player-service/src/main/java/it/unipi/monstertamers/playerservice/player/application/PlayerStateService.java`
- `services/player-service/src/main/java/it/unipi/monstertamers/playerservice/player/domain/Charter.java`
- `services/player-service/src/main/java/it/unipi/monstertamers/playerservice/player/persistence/PlayerStateRepository.java`
- `services/player-service/src/main/java/it/unipi/monstertamers/playerservice/security/SecurityConfiguration.java`
- `services/player-service/src/main/resources/db/migration/V2__create_player_state.sql`
- `services/player-service/src/test/java/it/unipi/monstertamers/playerservice/PlayerLiveComponentTests.java`
- `services/player-service/src/test/java/it/unipi/monstertamers/playerservice/PlayerMigrationCommandIntegrationTests.java`
- `services/player-service/src/test/java/it/unipi/monstertamers/playerservice/PlayerPersistenceIntegrationTests.java`
- `services/player-service/src/test/java/it/unipi/monstertamers/playerservice/PlayerProfileControllerTests.java`
- `services/player-service/src/test/java/it/unipi/monstertamers/playerservice/PlayerRankTests.java`
- `tests/collections/README.md`
- `tests/collections/player-service.postman_collection.json`

Remaining technical limits remain unchanged: Docker sibling networking, deployed Compose/TLS/Keycloak, trusted distributed Standing settlement and Collection-backed onboarding. Hosted CI must be checked on the resulting PR; local success alone is not a hosted CI result.
