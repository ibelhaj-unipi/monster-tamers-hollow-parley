# docs(collection): document the API, acceptance criteria and final review

## What and why

Collection now has a single [OpenAPI contract](../openapi/collection-service.yaml) for all 18 operations, with browser and service credentials, examples and retry behavior. It documents the difference between an empty collection and missing Player state, the named-team lifecycle and the private snapshot and settlement calls. The [README](../../services/collection-service/README.md) covers setup, data ownership, endpoints, configuration and testing.

The [acceptance table](acceptance.md) maps Collection's part of 10 RED and 2 YELLOW stories to observable outcomes and tests. The criteria and dependencies are **TEAM PROPOSALS**. The [design note](design-decisions.md) explains Bond, ownership, replay and client responsibilities. The [review checklist](final-review.md) records the remaining delivery risks.

This documentation pass changes no runtime behavior, dependency, schema, security rule or CI job. The preceding cleanup commits removed an unused test dependency, tidied two test files and extended the service ignore rules.

## How tested

- Compared the curated contract with springdoc 3.2.0 discovery in an isolated MVC test. All 18 operations on 13 paths matched, including six internal operations.
- Validated OpenAPI 3.1, checked 38 JSON examples against their schemas and ran `node docs/tests/collection-service/generate.mjs --check`. Both formats match the same 60 cases. Each expected HTTP status is documented.
- Matched the ten seed image references to SVG files. Verified the proposed story rows and dependency IDs against the Project backlog sheet.
- Validated the Compose overlay using the example environment files. The app and migrator use UID 10001, PostgreSQL uses `postgres` and all three services keep their ports private.
- Prior local verification on the cleanup code passed 123 Maven tests and SpotBugs with zero findings. Docker built the image. Bruno and Newman each passed the 60-case suite through a separate opt-in `CollectionCliIT` run.
- [Earlier provider checks](named-team-review.md) passed 13 starter cases and one two-player gameplay case against unchanged Collection production sources. The fixture supplied signed credentials and the encounter result.

## What remains unverified

No fresh hosted CI, combined Compose deployment, real issuer-to-browser flow or Gateway load test was run for these docs. The local Trivy scan stalled. Recheck the final image digest in CI. The stock database connection lacks TLS, storage encryption evidence is pending and Alpine upgrade revisions can change. The proposed US-15 check for removing a team member while retaining ownership still needs to run.

## Questions for integration owners

**Encounter**

- How will the live client obtain a fresh signed `player_id` for each acting player, including after credentials rotate?
- Can the final run demonstrate selection of a second named team, stale-version rejection, unchanged admission replay and ordered delivery of every result, including Truce and Rebuff?
- Can we see an interrupted acknowledgement retried with the original command, followed by receipt verification and one reward effect after restart?

**Gateway and frontend**

- Does the final HTTPS allowlist forward the named-team routes and authenticated SVG requests unchanged, reject all `/internal` descendants and avoid the obsolete single-team rewrite?
- Do browser JWTs carry both public audiences without internal privileges? Are `Location`, status codes, correlation IDs and structured errors preserved?
- Which combined revision will be used for the two-player starter, owner-isolation and restart run through the browser and the Gateway-only Locust test?
