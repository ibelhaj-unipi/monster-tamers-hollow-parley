# Monster Tamers: Hollow Parley Team Handover

## Project And Gameplay Status

Monster Tamers: Hollow Parley uses the official prepare → encounter → result → progress loop. The complete [owner-selected v1.0 rulebook](gameplay/hollow-parley-rules-v1-proposed.md) contains the ten-species content, exact gameplay calculations and cross-service reward protocol, with mathematical/document QA. Its status is **APPROVED BY PROJECT COORDINATOR — v1.0 DEVELOPMENT BASELINE**. Publication for team review does not approve gameplay or authorize implementation. The [original decision draft](gameplay/hollow-parley-specification-draft.md) remains an unchanged audit archive; earlier alternatives are not active v1.0 choices.

Historical foundation before the 2026-11-10 Player milestone: the implementation was a partial Player Service foundation: an authenticated self-profile endpoint, PostgreSQL persistence, a Flyway V1 schema, a one-shot migration command, a runtime-only database role for the long-running app, and focused tests. The local Compose stack has no Gateway; historical sibling-container TCP verification failed in the recovery environment, and no new runtime verification is claimed in this documentation change. At that point no gameplay, Collection Service, Encounter Service, frontend, or complete-backend startup was implemented.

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

The remaining workbook stories are GREEN nice-to-haves. US-08 one-time Charter choice and US-13 duplicate-driven Bond improvement are owner-selected proposed v1.0 scope pending team approval; their criteria remain group-designed. Maintain observable acceptance criteria and explicit dependencies for every RED/YELLOW story in the completed backlog.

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
- `docs/requirements-traceability.md`: team requirement/status evidence; update it as work is verified.
- `docs/team-review.md`: publication allowlist, exclusions and team review instructions.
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

## Verified Status And Gates (historical execution evidence)

- Recovery-session Maven result (2026-11-08; not rerun for this docs-only publication): 16 tests passed, including Flyway idempotence, production bootstrap execution, ownership, and positive/negative role privileges.
- Recovery-session configuration-test result (2026-11-08; these are not live REST component tests): 5 tests passed.
- `docker compose --env-file .env.example config --quiet`: passed.
- A minimal two-container TCP server/client on a fresh user bridge resolved the service alias but timed out; the server accepted loopback locally. Only this Codespace Docker engine is configured, so an independent Docker environment could not be tested.
- In a separate disposable Compose project, PostgreSQL became healthy, but the migrator timed out before V1. The application was not created because it correctly depends on migration completion. This environment-specific failure remains open; do not infer a repository defect or a successful deployment.
- Existing named volumes were not changed by diagnostics. TLS, at-rest encryption, full-backend startup, all-service non-root runtime verification, and system testing remain incomplete.

Keep the three gates separate:

- **Milestone correctness:** scoped behavior and tests pass independent QA. The migration-code/privilege slice has passing tests; live Compose migration remains blocked in this Codespace.
- **Feature-branch publication:** this documentation-only publication is explicitly authorized by the owner, subject to independent review of the exact allowlist. It does not approve gameplay, merge the PR, or imply a deployable complete backend.
- **Final professor compliance:** all mandatory RED/YELLOW stories and technical requirements need verified evidence, required artifacts, and no blocking gaps. This gate is not met.

## Confirmed Four-Person Work Split

The owner confirmed these responsibilities on 2026-11-08. GitHub usernames and issue assignments are not inferred. Complete owner-selected mechanics are available for review; coordinator approval is complete; individual student reviews remain unconfirmed. Owners may implement approved gameplay within their workstreams and coordinate shared contracts.

| Workstream / confirmed owner | Responsibility | Dependencies and handoff |
|---|---|---|
| A — IHEB | Player Service, integration, authentication coordination, CI and overall coordination | Coordinate official requirements, approval decisions, shared CI and milestone evidence; review cross-service contracts |
| B — YOUNES | Collection, catalogue, owned monsters, Bonds and teams | Review supplied catalogue/starters/Bonds/one-team rules; draft Collection snapshot and actual capture-receipt contracts; never share database access |
| C — KUMAR | Encounter, negotiation, results, rewards and history | Review supplied exact resolution rules; consume Collection snapshots; coordinate per-player resultSeq, actual Collection receipts and Player total settlement |
| D — ASAD | HTTPS API Gateway, Keycloak and Vue frontend | Coordinate issuer/audience and TLS trust with IHEB and service owners; frontend communicates only through Gateway and carries no authoritative gameplay rules |

Each owner maintains tests and documentation for their workstream. IHEB coordinates CI. Proposed shared-infrastructure procedure: IHEB, ASAD and affected service owners agree one editor for each Compose/certificate/workflow change before editing. This procedure is proposed, not an additional confirmed assignment. Protected Git publication still requires explicit authorization.

## Gameplay And Report Authority

The complete owner-selected v1.0 proposal supersedes active numerical/ownership placeholders without modifying the original draft. All four reviewers must record the exact revision, decision and date before gameplay implementation proceeds. Document/math QA is not teammate approval.

**Integration invariant for team review:** Collection owns one entry per player/species, Bonds and one ordered team. Encounter commits the outcome plus resultSeq/intents and releases the gameplay gate at result commit, even while rewards are pending. Collection serializes actual capture/Bond changes and bonus entitlements into immutable receipts. Player verifies the actual receipt and atomically applies base plus bonus Standing once; services never use cross-database transactions. New encounters use committed state, not projected pending rewards.

A repository filename search on 2026-11-08 for `template`, `report` and `relazione` (excluding Git internals and generated Maven output) found no professor report-template artifact. The official template remains **BLOCKED / unavailable in this repository**; do not substitute an invented format. This search does not establish that no template exists outside the repository.

## First Tasks And Integration Milestones

1. **Team alignment:** reviewers use authorized local professor sources, review the complete owner-selected v1.0 rules and proposed acceptance criteria, and obtain the missing report template. No gameplay implementation until authority is recorded.
2. **Player deployment:** verify the one-shot migrator and Player app in a Docker environment where sibling-container TCP works; verify failed migrations block startup, app has no migration credentials, and persistence survives restart without deleting existing volumes.
3. **Contract checkpoint:** each service owner proposes versioned OpenAPI operations and data ownership; review the Gateway contract and service-to-service dependencies together before implementation.
4. **Service increments:** implement Collection and Encounter independently with owned PostgreSQL state, positive/negative component tests, non-root images, and approved gameplay rules.
5. **System integration:** Gateway HTTPS/OIDC, inter-service TLS, Bruno/Postman collections across at least three services, end-to-end core loop, frontend via Gateway only, and Locust against Gateway.
6. **Final verification:** CI static/dependency/image scans, complete RED/YELLOW backlog, architecture assessment, final report from the official template, README clean-checkout commands, and full `docker compose up` verification.

## GitHub Collaboration

Follow these team conventions; current branch-protection enforcement is not claimed by this document:

- Create a focused feature branch from `main`; never push directly to `main`.
- Use Conventional Commit-style messages, for example `feat(collection): add owned monster query` or `test(encounter): cover invalid team reference`.
- Open a pull request to `main` with scope, linked story/requirement IDs, exact test commands/results, known gaps, and migration/API notes.
- Request at least one teammate review; service-contract or security changes should also receive the relevant owner review.
- Resolve review comments, rerun affected tests, and merge only after approval and required checks. Do not rewrite shared branch history.
- Keep `.env`, professor source documents without redistribution permission, generated output, and private Mentor material out of Git. Do not use blanket staging commands.

Player foundation [PR #1](https://github.com/ibelhaj-unipi/monster-tamers-hollow-parley/pull/1) and CI [PR #2](https://github.com/ibelhaj-unipi/monster-tamers-hollow-parley/pull/2) are already merged. GitHub main was verified at `5a8217ae4200ee5fea4a2e40d8690a58382e728b` during documentation-publication preparation. [CI run 42384063651](https://github.com/ibelhaj-unipi/monster-tamers-hollow-parley/actions/runs/42384063651) passed on that revision; this is historical hosted evidence, not a new docs-publication run. The new documentation PR must use its own feature branch, exact allowlist and human review; do not reuse the old initial-publication instructions.

## Coordinator gameplay approval — 2026-11-10

IHEB approved the complete [Hollow Parley v1.0 development baseline](gameplay/hollow-parley-rules-v1-proposed.md). Gameplay implementation is no longer blocked by coordinator-level approval. Individual YOUNES/KUMAR/ASAD reviews remain unconfirmed. Historical missing-approval entries above are superseded on this date, not claims of implementation.

Ownership remains IHEB — Player/integration; YOUNES — Collection; KUMAR — Encounter; ASAD — Gateway/Vue. Player-local state/Charter/derived Rank may proceed. Reward settlement requires agreed Encounter result and trusted Collection receipt contracts; onboarding completion requires the Collection starter-grant provider. Track those technical dependencies separately. Numerical rule changes require a documented change proposal.

## Verified Player-local milestone — 2026-11-10

Player now persists Standing initialized to zero, derives Rank at 30/120, and supports authenticated own-state reads and one-time atomic Charter selection. V2 backfills existing profiles; runtime cannot update Standing. Fresh publication verification and exact scope are recorded in [Player milestone evidence](player-service/verification-2026-11-10.md). Trusted reward mutation and Collection-backed onboarding remain NOT IMPLEMENTED. Other service workstreams are untouched.
