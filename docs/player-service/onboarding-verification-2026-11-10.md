# Onboarding preparation verification — 2026-11-10

Base: main f1469a837d85cda6d82eb22d77410832993ce2d7.
Separate branch: `feat/player-onboarding-preparation`. Reward PR #9 and its
branch are preserved. No PR was merged.

Implemented a transport-independent coordinator, immutable receipt validation,
Store/Collection consumer ports and contract fakes. No Spring production bean,
HTTP endpoint, Collection implementation, database adapter or migration is added.
This avoids allocating the V3 migration already owned by unmerged PR #9 or
shipping an unagreed species-ID/receipt contract.

Executed on Java 21:

- `./mvnw -B clean verify spotbugs:check`: 35 tests, zero failures/errors,
  one pre-existing opt-in live skip; SpotBugs zero findings.
- Ten new onboarding tests passed: stable start/replay, concurrent starts/workers,
  policy redeployment, prerequisite failures, Collection outage, lost local
  completion after remote grant, invalid receipts and receipt immutability.
- Five Compose component tests passed; Compose configuration validates.
- Proposed onboarding source-record, current reward Player and Gateway specs
  pass OpenAPI 3.1 validation; Git whitespace check passes.

Mocks exercise consumer behavior and specified persistence semantics. They do
not prove actual PostgreSQL crash/concurrency behavior or Collection atomicity.
The production integration gate and required security tests are documented in
`starter-onboarding-preparation.md`. Collection agreement is tracked in issue #10.

PR review outcome: #5/#6 revised-design comments submitted; #7's unchanged
approved contract inspected without another review; #8 changes requested for
normalized-path confinement and frontend CI; #9 author compatibility comment
submitted, without self-approval. Frontend: 33 tests, type-check, lint and
production build passed. Hosted Player CI succeeded for #5/#6/#7/#9; #8 has no
associated workflow run and the existing workflow does not test frontend code.

Reward PR #9 was verified separately on its unchanged head 2d214d8: Maven clean
verify plus SpotBugs passed with 57 tests, zero failures/errors, two opt-in skips
and zero findings. The opt-in reward live test then passed against disposable
HTTPS JWKS/Collection fixtures and PostgreSQL, including its 18-request Postman
collection and receipt/state checks after application restart. This validates
the current reward contract, not compatibility with the unimplemented revised
identity, source-lookup or certificate-pinning proposals.
