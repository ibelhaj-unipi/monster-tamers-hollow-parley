# Monster Tamers: Hollow Parley Team Handover

## Project And Gameplay Status

Monster Tamers: Hollow Parley is a monster-collection game with a core loop of preparing a team, entering an encounter, resolving its result, and progressing the player's saved state. The official requirements describe that broad loop. The detailed approved rules for starter monsters, teams, encounter generation/resolution, capture, Bonds, rewards, and progression have not been supplied in this workspace as an approved gameplay specification. Do not invent or implement those rules until the team confirms the authoritative specification.

The current implementation is a partial Player Service foundation: an authenticated self-profile endpoint, PostgreSQL persistence, a Flyway V1 schema, a one-shot migration command, a runtime-only database role for the long-running app, and focused tests. The local Compose stack has no Gateway and cannot currently establish sibling-container TCP in this Codespace; see the verified status below. No gameplay, Collection Service, Encounter Service, frontend, or complete-backend startup is implemented.

## Authoritative Requirements

The professor's functional requirements and the workbook's **Project backlog** sheet are authoritative. The workbook's **Realistic backlog** sheet is not an authority for scope. The professor PDF and workbook are present locally but must remain outside any Git publication until redistribution permission is confirmed. This handover paraphrases their scope rather than copying the source documents.

The Project backlog marks these 18 stories RED / Core first delivery:

| Story | Scope summary |
|---|---|
| US-01 | Create a player account |
| US-02 | Log in |
| US-03 | Save and resume progress |
| US-06 | Receive an initial monster set |
| US-09 | View owned monsters |
| US-10 | Browse the monster catalogue |
| US-11 | View monster characteristics and media |
| US-12 | Add monsters earned or captured in encounters |
| US-14 | Create a team from owned monsters |
| US-15 | Replace or remove team members |
| US-16 | Validate a team against game rules |
| US-17 | Browse encounters and characteristics |
| US-18 | Start an encounter with a selected team |
| US-19 | Resolve encounters using the game rules |
| US-20 | View encounter outcomes and participating team |
| US-23 | View encounter history |
| US-24 | View a previous encounter's details |
| US-28 | Perform core game actions through a simple interface |

The Project backlog marks these two stories YELLOW / Second iteration or final delivery:

| Story | Scope summary |
|---|---|
| US-05 | Protect account data from unauthorized access or changes |
| US-25 | Protect collection, history, and progress from tampering or loss |

The remaining workbook stories are GREEN nice-to-haves, not first-delivery commitments unless the professor/team approves a scope change. Maintain observable acceptance criteria and explicit dependencies for every RED/YELLOW story in the completed backlog.

The professor's technical deliverables include: a microservices backend started by `docker compose up`; a Vue frontend outside Docker that calls only the HTTPS Gateway; REST/OpenAPI contracts; HTTPS/TLS and OAuth2/JWT security; service-owned persistence; non-root containers; component and integration collections covering at least three internal services; Locust performance tests against the Gateway; CI static/dependency analysis and image scanning; completed backlog and final report; and documented workflow YAML copies. See the traceability matrix for requirement IDs and evidence. Full professor compliance is not achieved by this partial foundation.

## Target Service Ownership

These are the approved target boundaries; Keycloak remains a proposed identity-provider choice, not a new gameplay authority.

| Component | Owns | Current status |
|---|---|---|
| Player Service | Player identity/profile and, after approved rules exist, Charter, Standing, and Rank | Profile self-provisioning and persistence implemented; progression rules absent |
| Collection Service | Catalogue, owned monsters, Bonds, and teams | Not implemented |
| Encounter Service | Sightings, approved encounter rules, results, and history | Not implemented |
| API Gateway | External HTTPS API entry point and routing/authentication boundary | Not implemented |
| Vue frontend | User interface only; no important gameplay logic | Not implemented |
| PostgreSQL | Separate database ownership for each service | Player database scaffold only |

Each service owns its data and REST contract. Other services must use versioned service APIs, never another service's tables or database credentials. The service that owns an API publishes its OpenAPI contract and coordinates breaking changes with consumers before implementation. The Gateway owns the external API surface; the frontend must not call internal services directly. Inter-service TLS and authorization remain mandatory work.

## Repository And Development

- `services/player-service/`: Spring Boot 4.1.2 / Java 21 service, executable migration command, tests, and V1 schema.
- `services/collection-service/`, `services/encounter-service/`, `gateway/`, and `frontend/`: reserved, currently unimplemented areas.
- `infrastructure/postgres/`: Player database bootstrap SQL.
- `tests/component/`, `tests/integration/`, and `tests/performance/`: current and planned test suites.
- `docs/api/`: current Player Service OpenAPI contract.
- `docs/requirements-traceability.md`: internal requirement/status evidence; update it as work is verified.
- `compose.yaml`: local Player migrator, Player Service, and PostgreSQL only.

Use the Maven wrapper and Python component tests:

```sh
cd services/player-service
./mvnw -B clean test
cd ../..
python3 -m unittest discover -s tests/component/player-service -v
docker compose --env-file .env.example config --quiet
```

For local Compose, copy `.env.example` to `.env`, replace placeholders with local credentials and valid OIDC settings, then run `docker compose up --build -d`. Inspect `docker compose ps -a` and `docker compose logs player-postgres player-migrator player-service`. Never publish `.env`. The long-running app receives runtime DB credentials only; the one-shot migrator receives schema-migration credentials. PostgreSQL also receives migration credentials in its environment for one-time role initialization, and Docker-daemon administrators can inspect container environments. Do not run `docker compose down --volumes` if the database volume contains data you need.

## Verified Status And Gates

- Latest fresh Maven result after one-shot migration isolation: 16 tests passed, including Flyway idempotence, production bootstrap execution, ownership, and positive/negative role privileges.
- Latest focused Compose component result: 5 tests passed.
- `docker compose --env-file .env.example config --quiet`: passed.
- A minimal two-container TCP server/client on a fresh user bridge resolved the service alias but timed out; the server accepted loopback locally. Only this Codespace Docker engine is configured, so an independent Docker environment could not be tested.
- In a separate disposable Compose project, PostgreSQL became healthy, but the migrator timed out before V1. The application was not created because it correctly depends on migration completion. This environment-specific failure remains open; do not infer a repository defect or a successful deployment.
- Existing named volumes were not changed by diagnostics. TLS, at-rest encryption, full-backend startup, all-service non-root runtime verification, and system testing remain incomplete.

Keep the three gates separate:

- **Milestone correctness:** scoped behavior and tests pass independent QA. The migration-code/privilege slice has passing tests; live Compose migration remains blocked in this Codespace.
- **Feature-branch publication:** a verified partial candidate may be considered with an exact allowlist, explicit limitations, and owner approval for this first publication. It does not imply a deployable complete backend.
- **Final professor compliance:** all mandatory RED/YELLOW stories and technical requirements need verified evidence, required artifacts, and no blocking gaps. This gate is not met.

## Proposed Four-Person Work Split

This allocation is a starting proposal; confirm each person's availability and skills at handover. All gameplay-specific work depends on obtaining and approving the missing detailed rules.

| Owner | Initial responsibility | Dependencies and handoff |
|---|---|---|
| Repository owner | Coordinate official requirements/story acceptance criteria; own Player Service, authentication boundary, integration decisions, and milestone evidence | First, confirm gameplay rules/template availability and keep the traceability matrix current; review all service contracts |
| Collaborator 1 | Collection Service skeleton, service-owned persistence, catalogue/collection/team API contracts | Agree initial monster content and team constraints first; coordinate contract with Encounter and Player owners |
| Collaborator 2 | Encounter Service skeleton, API contracts, component-test harness | Wait for approved encounter/resolution/capture/reward rules; consume team/collection contracts, never collection DB tables |
| Collaborator 3 | API Gateway and TLS/OIDC deployment, then gateway integration/Locust harness | Publish external OpenAPI boundary; coordinate issuer/audience and certificates with all services; no frontend direct-service calls |

Everyone owns tests and docs for their service. Rotate or pair on frontend and CI/security work after service APIs stabilize. Do not implement rewards, species, team validation, or encounter algorithms from assumptions.

## First Tasks And Integration Milestones

1. **Team alignment:** owner confirms access to official PDF/backlog, requests missing detailed gameplay rules and report template, and assigns story acceptance criteria. No gameplay implementation until authority is recorded.
2. **Player deployment:** verify the one-shot migrator and Player app in a Docker environment where sibling-container TCP works; verify failed migrations block startup, app has no migration credentials, and persistence survives restart without deleting existing volumes.
3. **Contract checkpoint:** each service owner proposes versioned OpenAPI operations and data ownership; review the Gateway contract and service-to-service dependencies together before implementation.
4. **Service increments:** implement Collection and Encounter independently with owned PostgreSQL state, positive/negative component tests, non-root images, and approved gameplay rules.
5. **System integration:** Gateway HTTPS/OIDC, inter-service TLS, Bruno/Postman collections across at least three services, end-to-end core loop, frontend via Gateway only, and Locust against Gateway.
6. **Final verification:** CI static/dependency/image scans, complete RED/YELLOW backlog, architecture assessment, final report from the official template, README clean-checkout commands, and full `docker compose up` verification.

## GitHub Collaboration

Until branch protections are configured, follow these team conventions manually:

- Create a focused feature branch from `main`; never push directly to `main`.
- Use Conventional Commit-style messages, for example `feat(collection): add owned monster query` or `test(encounter): cover invalid team reference`.
- Open a pull request to `main` with scope, linked story/requirement IDs, exact test commands/results, known gaps, and migration/API notes.
- Request at least one teammate review; service-contract or security changes should also receive the relevant owner review.
- Resolve review comments, rerun affected tests, and merge only after approval and required checks. Do not rewrite shared branch history.
- Keep `.env`, professor source documents without redistribution permission, generated output, and private Mentor material out of Git. Do not use blanket staging commands.

Initial partial foundation publication should use `feat/player-service-foundation` only after the owner approves the exact file allowlist and limitations. The planned initial commit subject is `feat(player): add persistent Player Service foundation`. Clearly disclose that the Compose app-to-database migration is blocked in this Codespace and that final compliance is not claimed.