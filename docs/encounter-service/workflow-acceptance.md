# Encounter engine and worker acceptance

This opt-in suite starts the real Encounter engine and scheduled settlement worker, real Player and Collection JAR processes, and three service-owned databases in one disposable PostgreSQL instance. It uses production role-init SQL and migration entrypoints, separate runtime accounts, verified HTTPS, configured caller identities and certificate pins.

From the repository root, on Linux with JDK 21 and Docker available:

```sh
(cd services/player-service && sh ./mvnw -B -DskipTests package)
(cd services/collection-service && sh ./mvnw -B -DskipTests package)
(cd services/encounter-service && sh ./mvnw -B \
  -Dtest=EncounterWorkflowLiveTests -Dencounter.workflow.live=true \
  -Dsurefire.reportNameSuffix=workflow-live test)
```

Build both provider JARs from the same checkout. Optional `encounter.workflow.player-jar` and `encounter.workflow.collection-jar` properties select explicit artifact paths. The fixture generates and removes its credentials; no deployment secrets or pre-existing accounts are required.

The test provisions two players through authenticated APIs, chooses Charters, completes verified starter allocation and creates owned teams. A test-only random generator supplies legal zero draws; the real sighting generator, snapshots and rules engine produce an Accord. The test never inserts monster ownership or Encounter results directly.

It then verifies:

- Concurrent admission replay preserves one result and encounter identifier.
- Another player cannot read that result or operation.
- Player unavailability leaves a durable capture receipt and pending Standing work.
- HTTPS fault relays return a retryable error after each real capture/Standing commit; the worker recovers all four receipts through authenticated GETs.
- Actual Encounter process restart resumes both players' settlement without duplicate effects.
- Frozen result facts and digests survive recovery unchanged.
- Further real encounters progress Alice to Standing 30 / Rank 2 while Bob remains at Standing 10.
- Runtime roles cannot create tables or connect to another service's database.
- A client without fixture trust rejects the service certificate.

The worker is enabled only inside the disposable test processes. Production flags remain disabled. Child processes receive an explicit fixture environment, not inherited application or database credentials. Surefire artifacts contain reports only; private keys, token files and process logs are not uploaded.

The independent **Encounter engine and worker HTTPS acceptance** CI job runs this suite. Existing Player, Collection, Encounter, Compose and security jobs remain separate. Provider packaging with `-DskipTests` does not replace those checks; failures in any of them stay visible.

JWTs come from a controlled test issuer. This suite does not implement production Keycloak issuance/renewal, browser/Gateway flows or production deployment verification. Q7 remains in #18/#58. Unlike the earlier client-only scenario, this suite executes the engine, persists its result and restarts the actual worker process.

Branch dependency: Kumar's live-settlement candidate `4c0e01b` plus the test correction `85e3512`. Review and incorporate those dependencies before targeting main; no teammate branch or production authorization policy is changed here.
