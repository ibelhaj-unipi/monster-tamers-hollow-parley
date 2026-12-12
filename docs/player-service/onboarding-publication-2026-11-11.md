# Starter onboarding publication

The feature branch preserves original onboarding commit `e8b1f7f` and adds
reward head `2d214d8` as a reconciliation parent. PR #9 remains open and its
branch is unchanged. The onboarding PR targets `feat/player-reward-settlement`
so its diff contains the onboarding milestone and the shared-file reconciliation.
This is an explicit dependency on #9, not authorization to merge either PR.

After #9 lands, refresh this branch from current main with an additive merge
and retarget the onboarding PR. Keep the original commits; no force-push is
needed. The earlier preparation PR #11 is separate and is superseded in scope
by this implementation; it was not closed or merged automatically.

## Reconciliation

Security dispatch keeps Collection-only onboarding reads separate from
Encounter-only Standing writes/reads. Public onboarding also respects the
reward public-token exclusion. Reward service, receipt schemas, settlement SQL
and its signed `player_id` requirement are unchanged. Mandatory timestamps,
30-second skew, HTTPS checks, receipt binding and onboarding certificate pins
remain enforced.

The Player OpenAPI now includes both APIs. Onboarding retains its own Flyway
history; reward V3 and existing migration checksums are unchanged. The committed
migration-order test verifies main V2 -> onboarding completion -> reward V3;
the regular integration suite also covers reward-first installation.

Database-only fixtures disable the background retry worker to isolate their
controlled database lifecycle. HTTPS fixtures restore both JVM TLS defaults
between suites. These changes affect test isolation, not production security
or the enabled production worker.

## Verification

Fresh Maven `clean verify spotbugs:check`: **93 tests, zero failures/errors,
three opt-in skips; zero SpotBugs findings**. Coverage includes authorization,
replay, retry, concurrent start/claim/completion, migration order, runtime
privileges and unchanged reward settlement behavior.

Five Python configuration tests, Compose configuration, workflow-document
parity, both OpenAPI 3.1 contracts and whitespace checks passed. Structural
comparison confirms the reward operation and receipt schemas are preserved.
The three opt-in HTTPS component suites passed together: **three tests, zero
failures/errors/skips**, executing registration's 9 requests, reward's 18 and
onboarding's 22, including receipt and progress verification after restart.

CI now accepts stacked PR bases and retarget events, validates OpenAPI and runs
registration/reward/onboarding HTTPS suites with pinned Newman 6.2.3. It retains
read-only permissions, pinned actions, SpotBugs and the dependency scan. Default
and live JUnit reports are counted separately. Hosted results are checked on
the published commit before handover.

## Collection handoff

`docs/api/collection-starter-consumer.openapi.yaml` is the exact mock-verified
consumer contract, with the human explanation in `starter-onboarding.md`.
Collection must implement the fixed three grants plus immutable receipt in one
transaction, permanent per-player deduplication, authenticated Player source
lookup and historical Bond-1 receipt entries. No Collection implementation was
changed or assumed available.

Remaining deployment dependencies are the real Collection provider, shared
TLS/JWKS/credential configuration and identity ADR #5's Q7 decision for reward
service tokens. Those are distinct from the verified Player-side milestone.
