# Player component collection

The nine-request collection checks self-profile provisioning/replay and rejection of missing, malformed, wrong-issuer, wrong-audience, expired, future-not-before and invalid-signature bearer tokens. It is a partial Player component artifact, not final professor compliance.

Run from `services/player-service` with Java 21, Docker/Testcontainers and Node/Newman available:

```sh
npm install --prefix /tmp/hp-player-newman newman@6.2.1 --no-audit --no-fund
./mvnw -B -Dtest=PlayerLiveComponentTests -Dplayer.live=true \
  -Dplayer.newman=/tmp/hp-player-newman/node_modules/.bin/newman test
```

The opt-in JUnit harness starts a fresh PostgreSQL container, runs the production initialization SQL and migration command, and starts the actual Spring application on a random loopback HTTPS port. An ephemeral HTTPS JWKS server supplies only test keys. Newman trusts the generated localhost certificate explicitly; TLS validation is never disabled. Generated certificate/key, passwords, JWT environment and raw Newman report are restricted to a temporary directory and removed in `finally`. No external identity provider or persistent user database is contacted. The application uses the runtime database role; migration credentials are not passed into the application configuration.

The test is skipped unless `player.live=true`; a normal Maven test run does not execute Newman. It asserts nine executed requests, fourteen assertions and zero failures, rather than treating a skipped request as success. This host-JVM test topology does not verify production Compose startup, production HTTPS configuration or sibling-container networking. Production application Docker non-root execution is a separate check; the test PostgreSQL container explicitly runs as postgres.

Execution status is recorded in the Player milestone evidence after the run. Do not publish generated local fixture environments or logs containing tokens. Newman is disposable test tooling; its installation does not add a production dependency.

## Executed evidence — 2026-11-10

The opt-in command completed successfully: **1 JUnit test, 0 failures, 0 errors, 0 skipped; Newman 9 requests, 14 assertions, 0 failures**. The live disposable PostgreSQL container's effective UID was asserted nonzero. The production initialization SQL and both current migrations ran before the runtime application started. This is fresh execution evidence for this milestone; the collection's historical draft description is preserved and does not imply production Compose/TLS acceptance.

An independent minimal Docker bridge probe observed PostgreSQL readiness on its own loopback (exit 0), while a sibling container's `pg_isready -h test-server -t 3` returned no response (exit 2). The probe removed only its own temporary container/network. DNS and the precise host datapath cause were not independently isolated. The approved host-JVM component topology bypasses that unavailable test transport; it does not change the service architecture or prove Compose startup works.

## Starter onboarding

`player-onboarding.postman_collection.json` has Pending and Ready folders for
the controlled HTTPS component fixture. Run through Maven with
`-Dtest=PlayerOnboardingLiveTests -Dplayer.onboarding.live=true` and, if needed,
`-Dplayer.newman=/path/to/newman`. The fixture supplies test-only tokens, a pinned
Collection server, PostgreSQL and the transition between folders. It then
repeats Ready after restarting Player with Collection unavailable.

## Reward settlement collection

`player-reward-settlement.postman_collection.json` contains 18 requests for internal authorization, ordered base rewards, maximum-Bond bonus verification, immutable replay, conflicting payloads, receipt reads and missing Collection receipts. It uses generated service tokens and receipt fixtures supplied by the opt-in harness:

```sh
./mvnw -B -Dtest=PlayerRewardLiveTests -Dplayer.reward.live=true \
  -Dplayer.newman=/tmp/hp-player-newman/node_modules/.bin/newman test
```

Run from `services/player-service` after installing Newman as above. The harness starts the real Player application over HTTPS, a disposable PostgreSQL database, and controlled HTTPS JWKS and Collection receipt endpoints. Both TLS peers use the generated certificate as an explicit trust anchor. Collection fixture requests require the temporary service credential. The harness closes and restarts the Spring application against the same database, then checks the stored receipt and Standing again.

Generated tokens, certificates, passwords and raw reports stay in a private temporary directory and are removed after the run. This collection requires the fixture environment; do not point it at a shared database. Execution results are recorded in the reward-settlement milestone notes after running the harness.
