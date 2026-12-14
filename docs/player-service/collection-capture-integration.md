# Player–Collection capture receipt verification

`PlayerCollectionCaptureLiveTests` runs the real Player application and a separately packaged Collection application over HTTPS, with two PostgreSQL databases. It exercises the capture provider merged in #53 and Player's existing receipt consumer. No Collection application code changes are required.

## Run locally

Use JDK 21 and a running Docker daemon. From the repository root:

```sh
(cd services/collection-service && sh ./mvnw -B -DskipTests package)
(cd services/player-service && sh ./mvnw -B \
  -Dtest=PlayerCollectionCaptureLiveTests \
  -Dplayer.collection.capture.live=true \
  -Dsurefire.reportNameSuffix=capture-live test)
```

The default JAR is `services/collection-service/target/collection-service-0.0.1-SNAPSHOT.jar`. Override it with `-Dplayer.collection.jar=/absolute/path/to/collection.jar` when needed. Build the JAR from the same checkout as the test.

The fixture creates temporary signing keys, certificates, token files and database passwords, then removes them. Each service runs with its own restricted database account after the production migration entrypoint runs with the migration account. HTTPS uses hostname validation, an explicit test trust store and configured certificate pins. No external identity server or deployment credentials are needed.

## Coverage and limits

The test verifies:

- Signed player binding, caller, audience and scope enforcement through the actual security filters. Rejected reward requests create no Standing receipts.
- Real Collection capture receipts consumed by Player, with digest verification and Standing updates.
- Immutable Player replay while Collection is unavailable; a new reward stays unapplied until Collection returns.
- Collection service restart against its existing database, stable receipt lookup and replacement of the Player receipt-read token file.
- Concurrent Player settlement requests return one new receipt and one identical replay, with one Standing increase.
- Named-team reads forward the signed browser JWT to the real Player state endpoint. Unknown identities remain unprovisioned; existing players can read an empty team list without creating a team.
- Untrusted HTTPS certificates fail verification.

The issuer and Encounter commands are controlled fixtures. The test does not run Encounter or Keycloak, prove authoritative Encounter result lookup, restart PostgreSQL, or complete starter onboarding. Provisioning alone deliberately leaves the player unready; a correctly authorized Player snapshot request returns `422` until onboarding completes.

The independent **Player–Collection capture receipt contract** CI job runs this suite. Collection's full Maven and SpotBugs checks remain a separate job; packaging here with `-DskipTests` does not replace them. Contract failures fail the job. Artifacts contain Surefire reports only, never the temporary credential directory.

## Current integration decisions

| Contract | Current main behavior / remaining work |
| --- | --- |
| Capture allocation | `PUT /internal/v1/encounter-captures/{encounterId}` is implemented. Writes require the configured Encounter caller, both Collection audiences, `collection:capture:write` and matching signed `player_id`. |
| Receipt verification | `GET` on the same path accepts the configured Player receipt-read identity with `collection:capture:read`; that read-only identity is not player-bound. Player compares the persisted receipt with its command before applying Standing. |
| Team admission | `POST /internal/v1/team-snapshots` requires `teamId`, `expectedTeamVersion` and `collection:team-snapshot:read`. Encounter admission now also requires `teamId`. |
| Public teams | Main exposes named teams at `/api/v1/teams` and `/{teamId}`. The [approved named-team agreement](../collection-service/named-team-review.md) records the gameplay decision. Support PR #57 reconciles Gateway/Vue on the #48/#47 stack; those changes remain unmerged. |
| Production credentials | The production mechanism for issuing player-bound service JWTs remains an identity-policy decision. The fixture demonstrates required claims without selecting an issuance mechanism. |
| Authoritative result lookup | Collection currently accepts a signed Encounter command. An additional authoritative Encounter result lookup remains a contract decision; this test does not claim to implement it. |

Keep live Encounter settlement disabled until the production credential contract and remaining service integration are verified. Preserve signed player binding and existing TLS validation during reconciliation.

See the [Encounter credential handoff](encounter-credentials.md) for the current route/scope matrix, issuance decision and activation acceptance checks.

## Verified main reconciliation — 14 December 2026

Local branch `test/receipt-contract-reconciliation` additively merges main `9396cd5` into PR #55 head `571b16b` in merge commit `d03a86a`. The single conflict was in the backend smoke test. Main's expanded `/api/v1/collection` and `/api/v1/teams` loop was retained, including the 404/error-code checks and confirmation that reads do not provision a Player. Production source, migrations and OpenAPI remain identical to main.

| Check | Result |
| --- | --- |
| Player regressions | 111 passed |
| Player HTTPS profile, reward and onboarding Postman suites | All three passed with signed JWTs |
| Collection Maven verification | 123 passed |
| Real Player–Collection capture receipt fixture | Passed, including concurrency, immutable replay, authorization and service restart recovery |
| Player and Collection SpotBugs | No findings |
| Python configuration checks / Compose resolution | 20 passed / valid |
| Player, Collection, starter-consumer and Encounter OpenAPI | All four valid |
| Workflow lint/parity, shell syntax and secret scan | Passed |

The first parallel run exhausted this host's VFS Docker storage. After removing unused rehearsal artifacts and running services sequentially, database checks passed. The first opt-in Player run also lacked the local Newman executable path; all three suites passed with `-Dplayer.newman=/workspace/tools/newman/node_modules/.bin/newman`. Those failed attempts remain recorded separately from the successful reruns.

This verifies the local reconciliation, not a new hosted CI run. Published #55 is unchanged and still needs a separately authorized additive update and hosted verification. The controlled issuer does not resolve production Encounter credential issuance or prove the browser gameplay loop.
