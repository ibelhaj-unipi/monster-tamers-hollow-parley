# Collection Service final review

Scope is the Collection contribution to sections 1–6 of the professor's `Monster_Tamer_Functional_Requirements.pdf`. The implementation baseline is `a8919bb`. This review distinguishes local service evidence from the final combined deployment. **Verified** means the stated check has evidence. **Not verified** means evidence is incomplete for this revision or environment. **Not done** means a required capability is absent from the configuration reviewed.

## Checklist

| Requirement | Status | Evidence and limits |
| --- | --- | --- |
| HTTPS service and outbound REST calls | Verified | [TLS configuration](../../services/collection-service/src/main/resources/application.yml) enables TLS 1.2/1.3 on 8443. The [self-signed certificate script](../../services/collection-service/scripts/generate-tls.sh), `JwksHttpsTests`, `PinnedPlayerRestClientConfigurationTests` and the separate HTTPS CLI run cover certificate trust and the service listener. |
| TLS on the database connection | Not done | The [stock overlay](../../compose.backend.yaml) connects to PostgreSQL on an isolated network without database TLS. Network isolation does not encrypt traffic. |
| Encryption of sensitive stored data | Not verified | Collection stores linked UUIDs and user-provided names. There is no field-level encryption. Obtain data classification, volume and backup encryption evidence from deployment owners. |
| Non-root Collection containers | Verified | [Dockerfile](../../services/collection-service/Dockerfile) runs as `10001:10001`. Compose sets this user for the app and migrator and `postgres` for the database. [Smoke checks](../../tests/component/backend-compose-smoke.sh) inspect the application container. |
| Pinned Maven dependencies and base images | Verified | [POM](../../services/collection-service/pom.xml) pins Spring Boot 4.1.2 for dependency management and SpotBugs plugin 4.9.3.0. [Wrapper](../../services/collection-service/.mvn/wrapper/maven-wrapper.properties) pins Maven 3.10.0. Maven builder, Temurin runtime and PostgreSQL images have digests. |
| Exact Alpine package revisions | Not done | The Dockerfile runs `apk upgrade` with package names. Patched versions can vary across builds using the same base digest. |
| REST and internal OpenAPI | Verified | [OpenAPI 3.1](../openapi/collection-service.yaml) validates. Springdoc and the curated contract agree on 18 operations across 13 paths, including six internal operations. All 38 JSON examples match their schemas. |
| Bruno and Postman positive and negative cases | Verified | [60 ordered requests](../tests/collection-service/README.md) per format cover each operation with success and error expectations. Both local CLI runs passed separately through `CollectionCliIT`. |
| Authentication, input checks and ownership | Verified | `SecurityConfiguration` denies unlisted operations. `PlayerIdentityLookupTests`, `RequestSecurityTests` and cases 14–25, 29–34 and 55–60 check authentication, input rejection and owner isolation. See [test sources](../../services/collection-service/src/test/java/it/unipi/monstertamers/collectionservice/). |
| Catalogue, team limits and admission | Verified | All ten V2 seed references match parseable SVGs. `SpeciesControllerTests`, `TeamValidatorTests`, `TeamServiceTests` and cases 03–09, 24–39 cover characteristics, pagination, membership, ordering and stale selection. |
| US-15 member removal with ownership retained | Not verified | Cases 35–36 reorder the same members. Run the [proposed removal check](acceptance.md#proposed-us-15-check) to confirm the removed monster remains available and an empty replacement leaves the saved team intact. |
| No client-driven rewards | Verified | Browser requests for grants, admission and settlement are forbidden. Cases 10, 13, 21–22, 44–45, 59–60 and `EncounterEffectsTests` cover attempted writes and untrusted inputs. Only the server determines Bond and bonus entitlement. |
| Permanent effects and recovery | Verified | [Migrations V1–V11](../../services/collection-service/src/main/resources/db/migration), `CollectionRepositoryConstraintTests` and `EncounterEffectsTests` cover constraints, rollback, idempotency and restart. [Provider results](named-team-review.md#local-results-on-2026-12-13) used disposable identities at `0582f19`. Collection production sources are unchanged since that revision. |
| Automated static analysis and runtime dependency gate | Verified | [CI](../../.github/workflows/ci.yml) runs Collection Maven and SpotBugs plus a Trivy image matrix. Local SpotBugs reported zero findings. Local `dependency:analyze` reports usage warnings for transitive and runtime dependencies. It does not check CVEs. |
| Zero HIGH or CRITICAL image vulnerabilities on this build | Not verified | Docker build succeeded. The local Trivy scan stalled. The earlier green hosted run `49035100616` covers `0582f19`. Retain the new run's result and image digest before sign-off. |
| Default Compose startup, Gateway-only browser access and full gameplay loop | Not verified | Collection uses an opt-in overlay with starters disabled. The [provider suite](../../tests/integration/collection-gameplay/README.md) uses real Player and Collection with signed fixtures and Encounter clients. Live token issuance, Vue, Gateway, Encounter resolution and scheduling remain [combined-stack checks](named-team-review.md#final-stack-acceptance). |
| Completed mandatory backlog and integration/performance tests | Not verified | [TEAM PROPOSALS](acceptance.md) cover Collection's part. The team must consolidate the backlog, record Bruno/Postman results through Gateway and run Locust against Gateway only. The [test guide](../tests/collection-service/README.md#locust-candidates-for-the-gateway-owner) gives suggested tasks. |

## Evidence and repeatability

The local pre-cleanup and post-cleanup Maven runs each passed the same 123 tests with zero failures, errors or skips. The two opt-in CLI invocations passed separately. The documentation pass ran springdoc and contract checks without repeating Docker-based tests. For reproduction use [Get Started](../../services/collection-service/README.md#get-started) and [the CLI guide](../tests/collection-service/README.md#run-both-formats-locally).

Springdoc 3.2.0 ran in an isolated Spring MVC test with the eight real controllers, mocked collaborators and no database or network listener. The comparison matched methods and paths, aligning the species placeholder `{id}` with `{speciesId}`. The property names of all 14 typed DTOs matched the corresponding schemas. The curated contract retains stable operation IDs and details that controller discovery alone cannot infer from `JsonNode` bodies, security filters, exception handlers and transactional outcomes. The deployed service exposes no docs route.

From the repository root with `openapi-spec-validator` 0.7.2, Node.js and Compose v2 available, check the contract, generated request sets and overlay. The example files are for configuration validation only. The rendered configuration confirmed the three non-root users and no published Collection ports. The Docker engine was unavailable for a fresh startup.

```sh
openapi-spec-validator docs/openapi/collection-service.yaml
node docs/tests/collection-service/generate.mjs --check
docker compose --env-file .env.example --env-file .env.backend.example -f compose.yaml -f compose.backend.yaml config --quiet
```

Record the combined commit, image digests, test results and outstanding [owner actions](requests-to-other-owners.md) before the team signs off. Exclude credentials and raw JWTs from evidence.
