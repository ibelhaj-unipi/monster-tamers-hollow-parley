# Proposed GitHub Issue Backlog

**Status: DRAFT ONLY. No GitHub issues or Projects were created.** This plan was prepared from the professor's functional-requirements PDF, only the workbook's authoritative **Project backlog** sheet, and the merged repository state. The workbook's **Realistic backlog** sheet is not a source of authority. The PDF and workbook remain excluded from Git publication pending redistribution permission; this file paraphrases their scope and does not reproduce them.

## Planning Rules

- Story statements and RED/YELLOW classification are official. `TR-01`–`TR-22` refer to the project's traceability identifiers, not professor-issued IDs.
- Proposed priorities, sizes, acceptance checks, file paths, and dependencies are planning recommendations, not official professor criteria.
- The Project backlog contains story statements but no acceptance-criteria or dependency links. Every dependency below is therefore **inferred**, unless marked none identified. Confirm against the Project backlog and get team approval before creating issues.
- The complete [owner-selected v1.0 rulebook](../gameplay/hollow-parley-rules-v1-proposed.md) has mathematical/document QA and remains **APPROVED BY PROJECT COORDINATOR — v1.0 DEVELOPMENT BASELINE**. Its original [36-decision draft](../gameplay/hollow-parley-specification-draft.md) is an unchanged audit archive, not the current rule proposal. No numerical gameplay source is missing; coordinator IHEB approved gameplay implementation on 2026-11-10; individual student reviews remain unconfirmed. The professor report template remains unavailable.
- “RED” and “YELLOW” are official release classifications; P0–P3 and S/M/L below are proposed project labels.
- Each issue is intended as a focused PR. Use one owning workstream; do not make concurrent edits to shared Compose/workflow files without coordination.
- Every acceptance test below is **proposed** unless it restates a high-level official story verbatim. It does not invent species, team limits, encounter math, capture rules, rewards, or progression rules.
- **Confirmed human workstream ownership (2026-11-08):** A — IHEB: Player Service, integration, authentication coordination, CI and overall coordination. B — YOUNES: Collection, catalogue, ownership, Bonds and teams. C — KUMAR: Encounter, negotiation, results, rewards and history. D — ASAD: HTTPS Gateway, Keycloak and Vue. These confirmed responsibilities do not approve gameplay mechanics and do not assign GitHub issues or establish GitHub usernames.
- **Shared-file coordination:** IHEB coordinates shared CI and overall integration. For `compose.yaml`, certificate/trust provisioning and shared infrastructure, proposed coordination is IHEB with ASAD and affected service owners agreeing one editor per change before work; this is a proposed collaboration procedure, not a new confirmed platform owner.

## Existing Verified Work (historical evidence)

These are status records, not new issue drafts:

| Work | Status and evidence |
|---|---|
| Player Service foundation | **Merged and VERIFIED for scoped behavior:** authenticated JWT self-profile provisioning, PostgreSQL persistence, Flyway V1, one-shot migration command, and role privilege tests. `./mvnw -B clean test`: 16 passed. This does not complete US-01 account registration/login or any progression rules. |
| Initial CI | **Merged and VERIFIED for current Player scope:** PR/push-to-main workflow, Temurin 21, Maven/Testcontainers, Python component tests, SpotBugs and Trivy. GitHub run 42383138029 passed: Maven 16/16, SpotBugs 0 findings, component 5/5, Trivy filesystem scan of `pom.xml` reported 0 vulnerability records, 8-file artifact uploaded. This is not a built-image scan or project-wide analysis. |
| Compose runtime | **BLOCKED in this Codespace:** independent peer TCP test and one-shot migrator timed out before V1; exact Docker host datapath cause unconfirmed. Full Compose startup remains mandatory final compliance work. |

## Draft Issues

### Workstream: Requirements And Architecture

#### DRAFT-01 — Complete authoritative RED/YELLOW acceptance backlog
- **Status / evidence:** REVIEW — Source coverage and draft recovery have scoped document QA; team approval of proposed criteria/dependencies remains pending.
- **Description:** Check every mandatory story against the workbook's Project backlog sheet; record observable acceptance criteria and dependencies by story ID. Mark proposed team criteria and inferred dependencies explicitly. Record coordinator approval of the complete v1.0 baseline and collect the remaining individual reviews and request the missing professor report template. Keep the Realistic backlog non-authoritative.
- **Requirement/story IDs:** TR-20; all RED US-01, US-02, US-03, US-06, US-09–US-12, US-14–US-20, US-23, US-24, US-28; YELLOW US-05, US-25.
- **Confirmed workstream owner / proposed task coordination:** Workstream A — IHEB (Player/integration owner, requirements-coordination role).
- **Dependencies:** None identified for source review. Detailed gameplay implementation depends on recorded coordinator approval (complete 2026-11-10) and separately agreed engineering contracts, not recovery of missing numerical content (inferred blocker).
- **Proposed acceptance criteria:** Every RED/YELLOW story has a source-checked statement, observable criteria, dependency IDs or explicit “none confirmed,” and status. Coordinator-approved rules are labelled as the development baseline; inferred dependencies and student acceptance criteria remain proposed until reviewed; the missing report template remains BLOCKED. Evidence cites the Project backlog, never the Realistic backlog.
- **Expected components/files:** `docs/backlog/` issue/backlog records; `docs/requirements-traceability.md` and `docs/team-review.md` (team review records).
- **Automated verification:** Script or review check that all 20 mandatory IDs occur once in the story matrix and link to criteria/status; QA cross-check against the Project backlog sheet.
- **Priority / size:** P0 / M.
- **Definition of done:** Workstream A — IHEB and QA review story coverage; proposed criteria/inferred dependencies are labeled; blocked authority is recorded; no gameplay rule is invented.

#### DRAFT-02 — Agree service contracts and data ownership
- **Status / evidence:** READY — Contract/artifact preparation can proceed from the owner-selected proposal; gameplay implementation and full acceptance evidence remain incomplete.
- **Description:** Define versioned contracts, identity fields, error conventions, inter-service call direction, and database ownership within the already approved Player, Collection, Encounter, and Gateway boundaries.
- **Requirement/story IDs:** TR-02, TR-07, TR-10, TR-11; relevant stories across services.
- **Confirmed workstream owner / proposed task coordination:** Workstream A — IHEB (integration coordination), with Workstreams B/C/D reviewing owned APIs and Gateway composition.
- **Dependencies:** DRAFT-01 for source/criteria review and the owner-selected v1.0 contracts; coordinator gameplay approval is complete; provider/consumer contract review precedes integration (all inferred). Contract design is not dependent on completed service implementations.
- **Proposed acceptance criteria:** Player, Collection, Encounter, and Gateway retain the approved boundaries and have one of the four owner roles; no service reads another service's tables; frontend calls only the Gateway; consumer/provider dependencies are documented; unresolved rule fields are marked proposed. This issue does not authorize changing service boundaries.
- **Expected components/files:** `docs/architecture/`; `docs/api/*.openapi.yaml`.
- **Automated verification:** OpenAPI validation; contract-diff check in CI; architecture/API review checklist.
- **Priority / size:** P0 / M.
- **Definition of done:** Each service owner approves its API/data boundary; no cross-database access is specified; unresolved gameplay contract decisions are blocked.

#### DRAFT-03 — Assess microservice architecture smells
- **Status / evidence:** BACKLOG — Dependent implementation or full-scope verification is absent; existing Player-only evidence does not satisfy this task.
- **Description:** Review the implemented and planned architecture against the course's permitted-smell rule; record evidence, decisions, and remediation tasks.
- **Requirement/story IDs:** TR-10.
- **Confirmed workstream owner / proposed task coordination:** Workstream D — ASAD (Gateway/Vue owner; shared-platform coordination proposed).
- **Dependencies:** DRAFT-02; meaningful assessment of the complete design depends on service contracts (inferred).
- **Proposed acceptance criteria:** Architecture diagrams and interaction paths are reviewed; every identified smell is recorded; any permitted exception is explained using the course definition; remediation tasks link to one of the four owner roles. Any service-boundary change is escalated for explicit owner approval, not authorized by this assessment.
- **Expected components/files:** `docs/architecture/` diagrams and assessment.
- **Automated verification:** Documentation link/reference checks; review checklist. Architecture judgment itself is manual.
- **Priority / size:** P1 / S.
- **Definition of done:** Reviewed assessment is stored, findings have linked issues, and no smell is silently treated as accepted.

### Workstream: Player Service And Identity

#### DRAFT-04 — Verify Player migrator and Compose startup on a working Docker bridge
- **Status / evidence:** BLOCKED — Approved gameplay/content, scoped security decision or required deployed environment is unavailable; see dependencies.
- **Description:** Reproduce the existing one-shot Flyway migrator and Player startup in an independent Docker environment with working sibling-container TCP; do not alter host networking or expose PostgreSQL to work around the Codespace failure.
- **Requirement/story IDs:** TR-01, TR-02, TR-14, TR-16; supports US-03 and US-05.
- **Confirmed workstream owner / proposed task coordination:** Workstream D — ASAD (Gateway/Vue owner; shared-platform coordination proposed), with Workstream A — IHEB (Player owner) reviewing.
- **Dependencies:** Existing merged Player foundation. Independent Docker environment availability is an inferred environmental dependency.
- **Proposed acceptance criteria:** PostgreSQL becomes healthy; migration job exits zero and applies V1; app starts only after successful migration; an intentionally failing migration or invalid migration credential produces a nonzero migrator exit and prevents app-container creation; app-created profile persists across restart; app environment lacks migration credentials; no existing volume is destroyed.
- **Expected components/files:** `compose.yaml`, `services/player-service/**`, `infrastructure/postgres/player-init.sql`, Compose tests.
- **Automated verification:** Disposable isolated Compose project, logs/exit status, JDBC/Flyway evidence, app persistence check, role privilege assertions, cleanup of only test resources.
- **Priority / size:** P0 / M.
- **Definition of done:** Hosted/independent Docker evidence is recorded, QA verifies success and failure paths, and the Codespace-specific failure is not misrepresented as resolved unless reproduced successfully.

#### DRAFT-05 — Provision Player accounts from authenticated identity
- **Status / evidence:** BACKLOG — Dependent implementation or full-scope verification is absent; existing Player-only evidence does not satisfy this task.
- **Description:** Map an approved authenticated identity to Player-owned profile creation/retrieval. Provider login and token issuance are tracked separately.
- **Requirement/story IDs:** RED US-01; TR-02, TR-07, TR-09, TR-17.
- **Confirmed workstream owner / proposed task coordination:** Workstream A — IHEB (Player Service owner).
- **Dependencies:** Existing Player self-profile foundation and DRAFT-22 identity/token contract decisions (inferred). Gateway login integration is a consumer, not a local provisioning prerequisite.
- **Proposed acceptance criteria:** First valid authenticated identity provisions one Player profile; retry returns the same profile without duplicate state; unauthenticated/malformed identity fails; request data cannot claim another identity.
- **Expected components/files:** `services/player-service/**`, Player OpenAPI contract and tests.
- **Automated verification:** Testcontainers idempotency/persistence tests; controller tests for missing/invalid identity and forged request body/claims.
- **Priority / size:** P1 / S.
- **Definition of done:** Approved registration-to-profile boundary is implemented and positive, negative, retry, and persistence tests pass.

#### DRAFT-06 — Persist and resume player progress
- **Status / evidence:** IN PROGRESS — Local Standing storage, derived Rank and immutable Charter selection passed scoped Player QA; see [2026-11-10 evidence](../player-service/verification-2026-11-10.md). Trusted receipt-based reward settlement and Collection-backed onboarding remain NOT IMPLEMENTED; engineering provider contracts are pending.
- **Description:** Persist Player-owned one-time Charter, Standing and derived Rank under the owner-selected v1.0 model under coordinator approval dated 2026-11-10; implement the trusted Collection-receipt-based Standing settlement boundary.
- **Requirement/story IDs:** RED US-03; owner-selected GREEN US-08; TR-02, TR-09, TR-11, TR-16.
- **Confirmed workstream owner / proposed task coordination:** Workstream A — IHEB (Player Service owner).
- **Dependencies:** DRAFT-01 rule approval, DRAFT-02 agreed StandingCommand/CollectionReceipt contract and DRAFT-05 authenticated identity (inferred). The shared receipt contract can be agreed before DRAFT-12 implementation; do not create a mutual implementation prerequisite.
- **Proposed acceptance criteria:** After approval, Charter is selected once; Standing starts at zero and Rank derives at 30/120. Player verifies the actual immutable Collection receipt over authenticated HTTPS and atomically applies base plus any authorized +5 bonus once per player/encounter/resultSeq. Replays do not change Standing; sequence gaps, forged receipts and cross-player access fail safely; state survives restart.
- **Expected components/files:** `services/player-service/**`, additive Flyway migrations, OpenAPI, Player tests.
- **Automated verification:** Persistence and Rank/Charter boundaries; atomic Standing/receipt tests; lost acknowledgements, changed bindings, out-of-order results and Collection receipt verification. Runtime tests remain required.
- **Priority / size:** P1 / M.
- **Definition of done:** Approved fields persist under Player ownership, tests prove resume and access isolation, and no progression rule is inferred.

#### DRAFT-07 — Enforce account data access controls
- **Status / evidence:** BACKLOG — Dependent implementation or full-scope verification is absent; existing Player-only evidence does not satisfy this task.
- **Description:** Complete YELLOW account-data protection across Gateway and Player-owned resources; do not treat JWT authentication alone as complete authorization.
- **Requirement/story IDs:** YELLOW US-05; TR-09, TR-16, TR-17.
- **Confirmed workstream owner / proposed task coordination:** Workstream A — IHEB (Player Service owner); Workstream D — ASAD reviews Gateway policy.
- **Dependencies:** DRAFT-05, DRAFT-06, and approved access policy (inferred).
- **Proposed acceptance criteria:** Cross-player reads/writes, forged owner identifiers, missing/invalid tokens, and unauthorized operations are rejected; allowed self-access works; no sensitive claims or credentials leak in responses/logs.
- **Expected components/files:** `services/player-service/security/**`, Gateway policy, Player API tests, authorization matrix.
- **Automated verification:** Positive and negative endpoint tests for each protected operation; token validation and ownership tests.
- **Priority / size:** P2 / M.
- **Definition of done:** Approved authorization matrix is enforced and all negative access cases pass. US-05 remains partial until the full account protection behavior is verified.

### Workstream: Collection Service

#### DRAFT-08 — Implement monster catalogue browsing
- **Status / evidence:** BLOCKED — Complete owner-selected v1.0 rules are available; coordinator approval is complete; required implementation/runtime evidence and engineering dependencies remain pending.
- **Description:** Build Collection-owned catalogue query and filtering for the official browse story.
- **Requirement/story IDs:** RED US-10; TR-02, TR-07, TR-09.
- **Confirmed workstream owner / proposed task coordination:** Workstream B — YOUNES (Collection Service owner).
- **Dependencies:** DRAFT-01, DRAFT-02, approved catalogue source/content (inferred).
- **Proposed acceptance criteria:** After rule approval, catalogue queries expose the ten owner-selected species, exact 0–10 base attributes, habitat, trait and rarity metadata from v1.0; invalid queries/unknown species fail predictably; no frontend dependency or invented species values.
- **Expected components/files:** `services/collection-service/**`, `docs/api/collection-service.openapi.yaml`, Collection migrations and tests.
- **Automated verification:** Component API tests for valid browse, invalid filter, and unknown identifier; OpenAPI validation.
- **Priority / size:** P1 / M.
- **Definition of done:** Catalogue API, owned persistence/read model, contract, and positive/negative tests pass.

#### DRAFT-09 — Implement monster details and media references
- **Status / evidence:** BLOCKED — Complete owner-selected v1.0 rules are available; coordinator approval is complete; required implementation/runtime evidence and engineering dependencies remain pending.
- **Description:** Return approved monster characteristics and image/media reference through the Collection API.
- **Requirement/story IDs:** RED US-11; TR-02, TR-07, TR-09, TR-16.
- **Confirmed workstream owner / proposed task coordination:** Workstream B — YOUNES (Collection Service owner).
- **Dependencies:** DRAFT-08; approved characteristics/media source (inferred).
- **Proposed acceptance criteria:** Every available species has a distinct original image and at least two characteristics that influence encounters (official PDF §4). Use the complete owner-selected v1.0 values under coordinator approval dated 2026-11-10; original image assets remain an implementation deliverable. Unknown IDs and malformed content are rejected.
- **Expected components/files:** Collection catalogue model/API, media metadata, OpenAPI and tests.
- **Automated verification:** Contract and response assertions; invalid-ID and malformed-content tests.
- **Priority / size:** P1 / S.
- **Definition of done:** Data source and fields are approved, API contract matches implementation, and positive/negative tests pass.

#### DRAFT-10 — Grant the approved initial monster set
- **Status / evidence:** BLOCKED — Complete owner-selected v1.0 rules are available; coordinator approval is complete; required implementation/runtime evidence and engineering dependencies remain pending.
- **Description:** Grant fixed Mossgrum, Quillwick and Glimmoth starters at Bond 1 once per player after team rule approval.
- **Requirement/story IDs:** RED US-06; TR-02, TR-09, TR-11, TR-16.
- **Confirmed workstream owner / proposed task coordination:** Workstream B — YOUNES (Collection Service owner).
- **Dependencies:** DRAFT-01 coordinator rule approval (recorded 2026-11-10), DRAFT-02 onboarding contract and DRAFT-05 canonical identity (inferred). Starter content is supplied in v1.0; it is not a missing-source blocker.
- **Proposed acceptance criteria:** Exactly one entry per player/species; the three fixed starters can form a valid first team. Repeated onboarding, new transport keys or policy redeployment never duplicate entries or increase Bonds. An ordinary client cannot grant arbitrary contents; a trusted starter receipt establishes readiness.
- **Expected components/files:** Collection onboarding endpoint/service, owned DB migration, Player identity contract, component tests.
- **Automated verification:** Test new account, retry, unauthenticated request, forged content, and persistence after restart.
- **Priority / size:** P1 / M.
- **Definition of done:** Team-approved starter rules/content are implemented exactly and all positive/negative/idempotency tests pass.

#### DRAFT-11 — List a player's owned monsters
- **Status / evidence:** BACKLOG — Dependent implementation or full-scope verification is absent; existing Player-only evidence does not satisfy this task.
- **Description:** Implement an authenticated owner-scoped collection query. DRAFT-10/DRAFT-12 populate production entries but are not prerequisites for isolated query tests.
- **Requirement/story IDs:** RED US-09; TR-02, TR-07, TR-09, TR-16.
- **Confirmed workstream owner / proposed task coordination:** Workstream B — YOUNES (Collection Service owner).
- **Dependencies:** DRAFT-05 canonical identity, DRAFT-02 owner-query contract and Collection persistence (inferred). Use synthetic owned fixtures for isolated tests.
- **Proposed acceptance criteria:** List only the caller's species-unlock entries, unique by player/species, with Bond 1–5 and versions. No duplicate monster instances, release or trading. Empty collection/query/error behavior is documented; cross-player access is rejected.
- **Expected components/files:** Collection API/service/repository, OpenAPI, component tests.
- **Automated verification:** Owner isolation, empty result, invalid ID, and database persistence tests.
- **Priority / size:** P1 / S.
- **Definition of done:** Owner-scoped endpoint and valid/invalid tests pass; no cross-service DB access exists.

#### DRAFT-12 — Apply an encounter-earned collection change
- **Status / evidence:** BLOCKED — Complete owner-selected v1.0 rules are available; coordinator approval is complete; required implementation/runtime evidence and engineering dependencies remain pending.
- **Description:** Apply the trusted Encounter capture decision to Collection-owned species/Bonds and persist the actual CollectionReceipt and bonus entitlement. Player alone applies Standing through the shared settlement protocol.
- **Requirement/story IDs:** RED US-12; owner-selected GREEN US-13; TR-02, TR-07, TR-09, TR-11, TR-16.
- **Confirmed workstream owner / proposed task coordination:** Workstream B — YOUNES (Collection Service owner); Workstream C — KUMAR (Encounter owner) reviews the result contract.
- **Dependencies:** DRAFT-01 coordinator approval (complete) and DRAFT-02/DRAFT-49/DRAFT-50 shared capture/result/receipt contract design (inferred). Contract agreement precedes implementation and runtime parity; no completed provider workflow is required for isolated consumer tests.
- **Proposed acceptance criteria:** Collection applies each contiguous per-player resultSeq once, including no-capture results. A new captured species starts at Bond1; a duplicate grows by1 up to5; already-at-Bond5 captures create exactly one +5 Standing entitlement. Commit ownership/Bond state, sequence, actual immutable receipt and zero-or-five entitlement/outbox atomically. A 4→5 capture gives no bonus; client-authored amounts, changed bindings and sequence gaps cannot mutate state. Player verifies the receipt and settles base plus bonus once; no cross-database transaction.
- **Expected components/files:** Collection award API/event handler, Encounter result contract, persistence migrations and tests.
- **Automated verification:** Exact capture/Bond boundary and actor tests; same semantic encounter with new transport IDs; crash/ACK-loss around local commit; ordered Bond4→5→5 captures produce bonuses0/5 and total Standing delta25 for two Tier1 Accords; zero receipts advance ordering.
- **Priority / size:** P1 / M.
- **Definition of done:** Collection, Encounter and Player owners review the contract; independent QA verifies local transaction/receipt tests and scoped integration evidence. Abstract protocol QA in the rulebook is not runtime verification.

#### DRAFT-13 — Create and edit collection teams
- **Status / evidence:** BLOCKED — Complete owner-selected v1.0 rules are available; coordinator approval is complete; required implementation/runtime evidence and engineering dependencies remain pending.
- **Description:** Persist one saved ordered team of owned species; support replacement, removal and reordering under coordinator approval dated 2026-11-10.
- **Requirement/story IDs:** RED US-14, US-15; TR-02, TR-07, TR-09, TR-11.
- **Confirmed workstream owner / proposed task coordination:** Workstream B — YOUNES (Collection Service owner).
- **Dependencies:** DRAFT-05, DRAFT-11 and DRAFT-02; recorded team approval of the v1.0 one-team/species rules (inferred).
- **Proposed acceptance criteria:** Exactly one saved team per player. Save zero–three distinct owned species; zero is an invalid preparation draft, while one–three are required for encounters. First member is Lead. Reject foreign/unowned/duplicate species and stale-version edits; no instance-based ownership or independent conflicting Lead field.
- **Expected components/files:** Collection team API/domain/repository/migrations, OpenAPI and tests.
- **Automated verification:** Valid create/edit/remove; non-owned/unknown monster; cross-player mutation; invalid duplicate/size cases when specified.
- **Priority / size:** P1 / M.
- **Definition of done:** Team persistence and ownership checks pass; all rule-dependent validations cite approved rules.

#### DRAFT-14 — Validate teams against approved game rules
- **Status / evidence:** BLOCKED — Complete owner-selected v1.0 rules are available; coordinator approval is complete; required implementation/runtime evidence and engineering dependencies remain pending.
- **Description:** Implement server-side team validation used before encounter start.
- **Requirement/story IDs:** RED US-16; TR-02, TR-07, TR-09, TR-11.
- **Confirmed workstream owner / proposed task coordination:** Workstream B — YOUNES (Collection Service owner).
- **Dependencies:** DRAFT-01 rule approval, DRAFT-02 validation/snapshot contract and DRAFT-13 saved team (inferred).
- **Proposed acceptance criteria:** Server validates one–three distinct owned species and versions for admission; an empty saved draft cannot start. Return stable reasons. Snapshot ordered species/Bonds/traits atomically in Collection; later edits do not rewrite an accepted encounter. Client validation is never authoritative.
- **Expected components/files:** Collection validation domain/service/API, contract schemas and tests.
- **Automated verification:** Table-driven positive and one-negative-case-per-approved-rule tests; invalid identity/reference tests.
- **Priority / size:** P1 / M.
- **Definition of done:** Rule source is approved and linked; server-side tests cover valid and invalid cases; Encounter consumes the contract.

### Workstream: Encounter Service And History

#### DRAFT-15 — Browse available encounters
- **Status / evidence:** BLOCKED — Complete owner-selected v1.0 rules are available; coordinator approval is complete; required implementation/runtime evidence and engineering dependencies remain pending.
- **Description:** Implement encounter discovery and characteristics from approved encounter/sighting data.
- **Requirement/story IDs:** RED US-17; TR-02, TR-07, TR-09, TR-11.
- **Confirmed workstream owner / proposed task coordination:** Workstream C — KUMAR (Encounter Service owner).
- **Dependencies:** DRAFT-01 coordinator approval (complete), DRAFT-02 and DRAFT-41 availability/lifecycle contract (inferred). Exact tier/rarity/jitter content is already supplied in v1.0.
- **Proposed acceptance criteria:** After approval, one OPEN sighting per player uses an unlocked tier, exact rarity weights, uniform within-rarity species choice and persisted independent jitter. Existing OPEN sighting requests do not reroll it. All lower tiers remain available after rank promotion; invalid queries or unauthorized sightings fail safely.
- **Expected components/files:** `services/encounter-service/**`, encounter migrations, OpenAPI, component tests.
- **Automated verification:** Valid browse, invalid query, unavailable/unknown encounter tests.
- **Priority / size:** P1 / M.
- **Definition of done:** Approved data/fields are persisted by Encounter Service and API tests pass.

#### DRAFT-16 — Start an encounter with a selected team
- **Status / evidence:** BLOCKED — Complete owner-selected v1.0 rules are available; coordinator approval is complete; required implementation/runtime evidence and engineering dependencies remain pending.
- **Description:** Start an encounter from the authenticated player’s valid selected team, coordinating with Collection over its API.
- **Requirement/story IDs:** RED US-18; TR-02, TR-07, TR-09, TR-11, TR-15.
- **Confirmed workstream owner / proposed task coordination:** Workstream C — KUMAR (Encounter Service owner).
- **Dependencies:** DRAFT-02/DRAFT-41 lifecycle and snapshot contract design plus DRAFT-13, DRAFT-14 and DRAFT-15 (inferred); coordinator rule approval (recorded 2026-11-10) precedes implementation. Gateway deployment is not a local endpoint prerequisite.
- **Proposed acceptance criteria:** Admit only the player's valid ordered team and an available sighting, consume it once and enforce one admitted encounter awaiting a durable gameplay result. Snapshot actual committed Collection/Player state. Replay precedes mutable validation; rejection/timeouts cannot invent a result, consume a second sighting or create resultSeq gaps.
- **Expected components/files:** Encounter API/domain/repository, Collection client contract, migrations and tests.
- **Automated verification:** Valid start; unauthorized team; invalid team; unknown encounter; duplicate/illegal transition; downstream timeout/failure handling.
- **Priority / size:** P1 / M.
- **Definition of done:** Authenticated start operation is contract-tested and all failure paths leave consistent state.

#### DRAFT-17 — Implement one approved encounter-resolution slice
- **Status / evidence:** BLOCKED — Complete owner-selected v1.0 rules are available; coordinator approval is complete; required implementation/runtime evidence and engineering dependencies remain pending.
- **Description:** Implement a reviewable slice of the owner-selected seventeen-step backend calculation under coordinator approval dated 2026-11-10; carry the exact complete rulebook and golden fixtures into subsequent slices rather than inventing formulas.
- **Requirement/story IDs:** RED US-19; TR-02, TR-07, TR-09, TR-11, TR-16.
- **Confirmed workstream owner / proposed task coordination:** Workstream C — KUMAR (Encounter Service owner).
- **Dependencies:** DRAFT-01 approval, DRAFT-02/DRAFT-41 lifecycle/contract agreement and DRAFT-16 admitted snapshots (inferred).
- **Proposed acceptance criteria:** Use exact Lead base floor, unscaled Bond bonus, Pack/Keystone/Charter order, wild floor+jitter/traits, raw >= comparisons, Steadfast adjustment and raw-only Flawless margin. Both success/failure are reachable. Commit one immutable result plus per-player resultSeq and durable Collection intent locally; release the gameplay gate at this result commit, even if rewards remain pending. A frontend outcome or retry cannot reroll it.
- **Expected components/files:** Encounter rules/domain service, persistence/migrations, API contract and tests.
- **Automated verification:** Rulebook F01–F04/T01–T13 and each implemented trait/order boundary; immutable replay, result/intents commit and gate release while reward workers are unavailable. Document remaining rule-slice coverage without claiming the full story complete.
- **Priority / size:** P1 / M.
- **Definition of done:** This single rule slice has an approved source, is server-authoritative, and its positive, negative, idempotency, and persistence tests pass. Remaining rule families are separate issues.

#### DRAFT-18 — Return encounter result details
- **Status / evidence:** BLOCKED — Complete owner-selected v1.0 rules are available; coordinator approval is complete; required implementation/runtime evidence and engineering dependencies remain pending.
- **Description:** Expose the result and participating team for an authorized encounter owner.
- **Requirement/story IDs:** RED US-20; TR-02, TR-07, TR-09, TR-11.
- **Confirmed workstream owner / proposed task coordination:** Workstream C — KUMAR (Encounter Service owner).
- **Dependencies:** DRAFT-17 (inferred).
- **Proposed acceptance criteria:** Read only the owner's persisted outcome, ordered participating-team snapshot and exact raw/effective calculation trace. Show reward PENDING/RECONCILED/REQUIRES_REVIEW as a separate advancing projection; it cannot rewrite the immutable gameplay result. Unknown/foreign result IDs are uniformly hidden.
- **Expected components/files:** Encounter result API, DTO, OpenAPI and component tests.
- **Automated verification:** Success/failure result reads, unknown ID, cross-player access, and consistency with persisted team/result.
- **Priority / size:** P1 / S.
- **Definition of done:** Read API is owner-scoped and contract/negative tests pass.

#### DRAFT-19 — List prior encounters
- **Status / evidence:** BLOCKED — Complete owner-selected v1.0 rules are available; coordinator approval is complete; required implementation/runtime evidence and engineering dependencies remain pending.
- **Description:** Implement owner-scoped encounter history backed by Encounter Service persistence.
- **Requirement/story IDs:** RED US-23; TR-02, TR-07, TR-09, TR-11, TR-16.
- **Confirmed workstream owner / proposed task coordination:** Workstream C — KUMAR (Encounter Service owner).
- **Dependencies:** DRAFT-17 and DRAFT-41 (approved result lifecycle/termination) (inferred).
- **Proposed acceptance criteria:** List only the owner's prior immutable results, including records whose rewards remain pending. Document deterministic ordering/cursor behavior; retain outcomes/team snapshots across restart and later team/content edits. Do not hide history until reward reconciliation.
- **Expected components/files:** Encounter history query/API/schema/OpenAPI/tests.
- **Automated verification:** Own/empty history, cross-player, invalid pagination/filter, persistence and ordering tests once policy is agreed.
- **Priority / size:** P1 / S.
- **Definition of done:** Owner isolation and query behavior are documented and positive/negative tests pass.

#### DRAFT-20 — Read prior encounter details
- **Status / evidence:** BLOCKED — Complete owner-selected v1.0 rules are available; coordinator approval is complete; required implementation/runtime evidence and engineering dependencies remain pending.
- **Description:** Return details for a selected historical encounter without permitting cross-player access.
- **Requirement/story IDs:** RED US-24; TR-02, TR-07, TR-09, TR-11, TR-16.
- **Confirmed workstream owner / proposed task coordination:** Workstream C — KUMAR (Encounter Service owner).
- **Dependencies:** DRAFT-19 and DRAFT-41 (inferred).
- **Proposed acceptance criteria:** Return the original owned encounter's result, participating team and rule/content snapshots after later edits, with a separate current settlement projection. Unknown/cross-player IDs are hidden; receipt updates never rewrite the historical calculation.
- **Expected components/files:** Encounter history API/DTO/OpenAPI/tests.
- **Automated verification:** Valid detail, unknown ID, cross-player ID, and consistency assertions.
- **Priority / size:** P1 / S.
- **Definition of done:** Detail endpoint is owner-scoped, documented, and all positive/negative tests pass.

### Workstream: Gateway, Identity, And Frontend

#### DRAFT-21 — Implement Gateway external API and routing
- **Status / evidence:** BACKLOG — Dependent implementation or full-scope verification is absent; existing Player-only evidence does not satisfy this task.
- **Description:** Create the external HTTPS REST entry point and route versioned public operations to internal service APIs.
- **Requirement/story IDs:** TR-01, TR-02, TR-05, TR-07, TR-11, TR-13, TR-15.
- **Confirmed workstream owner / proposed task coordination:** Workstream D — ASAD (Gateway/Vue owner; shared-platform coordination proposed).
- **Dependencies:** DRAFT-02 and provider API contracts; gameplay endpoints may follow later (inferred).
- **Proposed acceptance criteria:** Gateway exposes only documented routes; upstream errors/timeouts are handled; no frontend-facing route exposes DB/internal credentials; internal services are not directly reachable by frontend.
- **Expected components/files:** `gateway/**`, `docs/api/gateway.openapi.yaml`, Compose wiring and Gateway tests.
- **Automated verification:** Route contract tests, unauthorized/unknown route, upstream unavailable, and OpenAPI validation.
- **Priority / size:** P0 / M.
- **Definition of done:** External contract and routing are reviewed and tests prove only Gateway is the public backend path.

#### DRAFT-22 — Establish identity-provider and token policy
- **Status / evidence:** READY — Contract/artifact preparation can proceed from the owner-selected proposal; gameplay implementation and full acceptance evidence remain incomplete.
- **Description:** Decide and document the OAuth2/OIDC provider/deployment and issuer, audience, login, token lifetime, key rotation, and service-validation policy. Keycloak remains a proposed implementation choice.
- **Requirement/story IDs:** RED US-01, US-02; YELLOW US-05; TR-05, TR-17.
- **Confirmed workstream owner / proposed task coordination:** Workstream D — ASAD (Gateway/Vue owner; shared-platform coordination proposed).
- **Dependencies:** DRAFT-01 and course Access Security lab specification (inferred/blocked if unavailable).
- **Proposed acceptance criteria:** Provider choice is approved by team; token validation ownership is explicit at Gateway and service boundaries; secrets/callback URLs/client audiences are documented without committing credentials; lab-specific unknowns are listed.
- **Expected components/files:** ADR in `docs/architecture/`, `infrastructure/keycloak/` if approved, auth configuration docs.
- **Automated verification:** Configuration schema/compose validation and token-validation test plan; deployment integration tests follow in DRAFT-23.
- **Priority / size:** P0 / S.
- **Definition of done:** Team-approved ADR cites authoritative security constraints; no runtime provider choice is silently assumed.

#### DRAFT-23 — Implement OAuth2 login and JWT authorization
- **Status / evidence:** BACKLOG — Dependent implementation or full-scope verification is absent; existing Player-only evidence does not satisfy this task.
- **Description:** Deploy the approved IdP and connect Gateway/services to authenticated player identity; implement login/account path using approved provider configuration.
- **Requirement/story IDs:** RED US-01, US-02; YELLOW US-05; TR-05, TR-17.
- **Confirmed workstream owner / proposed task coordination:** Workstream D — ASAD (Gateway/Vue owner; shared-platform coordination proposed); Workstream A — IHEB reviews Player identity mapping.
- **Dependencies:** DRAFT-22, DRAFT-05, DRAFT-21 (inferred).
- **Proposed acceptance criteria:** Successful login produces a token usable by the approved API path; missing, malformed, expired, future-not-before, wrong-issuer/audience, and invalid-signature JWTs are rejected; credentials never appear in source/logs.
- **Expected components/files:** `infrastructure/keycloak/**` (if approved), `gateway/**`, service security configuration, auth integration tests and `.env.example`.
- **Automated verification:** Test-only issuer/JWKS integration, positive/negative token matrix, unauthorized route checks; no real credentials in CI.
- **Priority / size:** P0 / M.
- **Definition of done:** Approved auth flow is end-to-end tested over the required transport; negative token cases fail closed.

#### DRAFT-24 — Build Vue shell and account interface
- **Status / evidence:** BACKLOG — Dependent implementation or full-scope verification is absent; existing Player-only evidence does not satisfy this task.
- **Description:** Create the frontend shell for the core player experience, with all backend requests sent exclusively through the Gateway.
- **Requirement/story IDs:** RED US-28; related US-01, US-02, US-03; TR-03, TR-05, TR-12.
- **Confirmed workstream owner / proposed task coordination:** Workstream D — ASAD (Gateway/frontend; human workstream owners confirmed; task coordination proposed).
- **Dependencies:** DRAFT-21, DRAFT-23 and agreed Player/Gateway contracts (inferred).
- **Proposed acceptance criteria:** App runs outside backend Compose; account/login/profile flows use only localhost HTTPS Gateway; no gameplay rules or auth decisions are implemented in browser; errors/loading/unauthorized states are handled.
- **Expected components/files:** `frontend/**`, frontend configuration/docs, browser tests.
- **Automated verification:** Build/lint/unit tests and browser/network tests proving no direct internal-service or DB requests.
- **Priority / size:** P1 / M.
- **Definition of done:** Accessible core shell runs independently and network tests show Gateway-only backend calls.

#### DRAFT-25 — Build collection and team interface
- **Status / evidence:** BLOCKED — Complete owner-selected v1.0 rules are available; coordinator approval is complete; required implementation/runtime evidence and engineering dependencies remain pending.
- **Description:** Add catalogue, owned collection, and approved team workflows to the frontend.
- **Requirement/story IDs:** RED US-06, US-09, US-10, US-11, US-14, US-15, US-16, US-28.
- **Confirmed workstream owner / proposed task coordination:** Workstream D — ASAD (Gateway/frontend; human workstream owners confirmed; task coordination proposed).
- **Dependencies:** DRAFT-08–DRAFT-14, DRAFT-21 and approved rules for starter/team behavior (inferred; rule-dependent parts blocked).
- **Proposed acceptance criteria:** UI can browse catalogue, view owned entries and manage/validate teams through Gateway contracts; server remains authoritative; API errors and invalid team response are rendered accurately.
- **Expected components/files:** `frontend/**`, browser tests and API client.
- **Automated verification:** Component/browser tests for valid flow, empty/error states, invalid team and unauthorized response; network interception asserts Gateway-only calls.
- **Priority / size:** P1 / M.
- **Definition of done:** Each exposed flow maps to a documented API; no client-only gameplay validation is treated as authoritative.

#### DRAFT-26 — Build encounter and history interface
- **Status / evidence:** BLOCKED — Complete owner-selected v1.0 rules are available; coordinator approval is complete; required implementation/runtime evidence and engineering dependencies remain pending.
- **Description:** Add encounter browse/start/results/history workflows through the Gateway.
- **Requirement/story IDs:** RED US-17, US-18, US-19, US-20, US-23, US-24, US-28.
- **Confirmed workstream owner / proposed task coordination:** Workstream D — ASAD (Gateway/frontend; human workstream owners confirmed; task coordination proposed).
- **Dependencies:** DRAFT-15–DRAFT-21 and approved encounter rules (inferred; rule-dependent screens blocked).
- **Proposed acceptance criteria:** UI presents available encounters, selected team, backend outcome, and history; the browser cannot determine outcome/reward; invalid ownership/lifecycle responses are handled.
- **Expected components/files:** `frontend/**`, API client, integration/browser tests.
- **Automated verification:** Success/failure result rendering, invalid encounter/team, unavailable service, cross-player history response, Gateway-only network tests.
- **Priority / size:** P1 / M.
- **Definition of done:** User-facing core encounter/history flow matches approved backend contracts and all test cases pass.

### Workstream: Security, Deployment, And Data Protection

#### DRAFT-27 — Verify full Compose startup and service-owned databases
- **Status / evidence:** BACKLOG — Dependent implementation or full-scope verification is absent; existing Player-only evidence does not satisfy this task.
- **Description:** Compose must build/start all backend services and databases while preserving service data ownership; do not connect application code to another service's database.
- **Requirement/story IDs:** TR-01, TR-02.
- **Confirmed workstream owner / proposed task coordination:** Workstream D — ASAD (Gateway/Vue owner; shared-platform coordination proposed).
- **Dependencies:** DRAFT-04, DRAFT-46–DRAFT-48 service registrations, and runnable service images/migrations (inferred). This is final orchestration verification, not a prerequisite for implementing service endpoints.
- **Proposed acceptance criteria:** A clean disposable environment starts Gateway and all internal services/owned stores; readiness reflects dependencies; database ports are not unnecessarily exposed; failed migration blocks only dependent service startup and reports failure clearly.
- **Expected components/files:** `compose.yaml`, service Dockerfiles, `infrastructure/postgres/**`, health checks.
- **Automated verification:** `docker compose config`, clean project `up --build --wait`, service health checks, migration/readiness negative tests, ownership tests; avoid destroying non-test volumes.
- **Priority / size:** P0 / M.
- **Definition of done:** Entire backend is demonstrated with disposable data and every service retains its own database boundary.

#### DRAFT-28 — Run containers as non-root with hardening
- **Status / evidence:** BACKLOG — Dependent implementation or full-scope verification is absent; existing Player-only evidence does not satisfy this task.
- **Description:** Apply and verify non-root runtime identity and appropriate container hardening for every service, gateway, database manager, and support container.
- **Requirement/story IDs:** TR-14.
- **Confirmed workstream owner / proposed task coordination:** Workstream D — ASAD coordinates; Workstreams A–C implement identity/hardening in their own Dockerfiles and Compose service entries.
- **Dependencies:** Service images/Compose entries (inferred).
- **Proposed acceptance criteria:** All containers run non-root; runtime UID/GID and filesystem/capability settings are justified; no service requires broad privileges.
- **Expected components/files:** Each service `Dockerfile`, `compose.yaml`, container tests/docs.
- **Automated verification:** Inspect running container user IDs in system test; fail CI if any required service runs as UID 0.
- **Priority / size:** P0 / M.
- **Definition of done:** Runtime identity evidence covers every container, including migrations and infrastructure helpers.

#### DRAFT-29 — Approve certificate and trust design
- **Status / evidence:** READY — Contract/artifact preparation can proceed from the owner-selected proposal; gameplay implementation and full acceptance evidence remain incomplete.
- **Description:** Define self-signed certificate issuance, SANs, rotation, trust distribution, revocation/replacement, and local/test handling before implementing TLS.
- **Requirement/story IDs:** TR-15, TR-17.
- **Confirmed workstream owner / proposed task coordination:** Workstream D — ASAD (Gateway/Vue owner; shared-platform coordination proposed).
- **Dependencies:** DRAFT-02, DRAFT-22 and course Security lab guidance (inferred; lab source currently unavailable).
- **Proposed acceptance criteria:** Certificate ownership and endpoint inventory are explicit; private keys are never committed; clients verify identity/chain; expiry/rotation and invalid-cert behavior are defined.
- **Expected components/files:** ADR under `docs/architecture/`, certificate provisioning design under `infrastructure/certificates/` (no secrets).
- **Automated verification:** Design review and test matrix for valid/expired/wrong-SAN/untrusted certs.
- **Priority / size:** P0 / S.
- **Definition of done:** Security/architect review accepts the trust model; protected certificate/key handling is documented before implementation.

#### DRAFT-30 — Enforce external Gateway HTTPS
- **Status / evidence:** BACKLOG — Dependent implementation or full-scope verification is absent; existing Player-only evidence does not satisfy this task.
- **Description:** Implement HTTPS on the external Gateway listener using the approved certificate/trust design, without relaxing JWT or hostname verification.
- **Requirement/story IDs:** TR-02, TR-05, TR-15, TR-17.
- **Confirmed workstream owner / proposed task coordination:** Workstream D — ASAD (Gateway/Vue owner; shared-platform coordination proposed).
- **Dependencies:** DRAFT-21, DRAFT-23, DRAFT-29 (inferred).
- **Proposed acceptance criteria:** Frontend uses HTTPS Gateway only; valid certificate succeeds; expired, wrong-host, and untrusted certificates fail; JWT remains enforced; no plain-HTTP fallback exists for protected endpoints.
- **Expected components/files:** `gateway/**`, Gateway Compose entry and external TLS tests.
- **Automated verification:** Positive HTTPS handshake and negative untrusted/expired/wrong-host tests; Gateway-only frontend contract test.
- **Priority / size:** P0 / M.
- **Definition of done:** External Gateway TLS is verified and private certificate keys are never committed.

#### DRAFT-31 — Sanitize service inputs and standardize error handling
- **Status / evidence:** BACKLOG — Dependent implementation or full-scope verification is absent; existing Player-only evidence does not satisfy this task.
- **Description:** Define the shared validation/error contract. Each service owner implements checks in that service's feature PRs; this issue owns only shared error conventions and audit criteria.
- **Requirement/story IDs:** TR-09, TR-16; all service endpoint stories.
- **Confirmed workstream owner / proposed task coordination:** Workstream D — ASAD (Gateway/Vue owner; shared-platform coordination proposed) defines the shared contract; Workstreams A–C are reviewers and retain implementation ownership in their service issues.
- **Dependencies:** Service APIs/contracts (inferred).
- **Proposed acceptance criteria:** Shared error schema and validation checklist define safe handling of malformed, oversized, unauthorized, unknown-reference, and rule-invalid input without leaking stack traces/secrets. Domain-specific checks are implemented by the corresponding service owner; gameplay-dependent validations remain blocked pending approved rules.
- **Expected components/files:** Shared error schema/checklist and documentation; service DTO/controller validation remains in each service's own feature issues.
- **Automated verification:** Positive and negative endpoint tests for each operation; static checks for validation annotations; fuzz/property tests where valuable.
- **Priority / size:** P1 / S.
- **Definition of done:** Shared error/validation contract is reviewed; service implementation and negative tests are tracked in each service issue, not combined into this PR.

#### DRAFT-32 — Design and implement sensitive-data encryption at rest
- **Status / evidence:** BLOCKED — Approved gameplay/content, scoped security decision or required deployed environment is unavailable; see dependencies.
- **Description:** Inventory sensitive persisted data and propose approved encryption/key-management controls; implement only after design approval and preserve data safely.
- **Requirement/story IDs:** TR-16; YELLOW US-25.
- **Confirmed workstream owner / proposed task coordination:** Workstream D — ASAD (Gateway/Vue owner; shared-platform coordination proposed) coordinates; Workstreams A–C review data classification for owned stores.
- **Dependencies:** Data inventory and protected-key-management decision (inferred; BLOCKED until design approval).
- **Proposed acceptance criteria:** Sensitive data classification, encryption boundary, key storage/rotation/recovery, backup encryption, and test evidence are documented; ciphertext-at-rest behavior is verified without exposing keys.
- **Expected components/files:** Security ADR, service DB/storage config, deployment secret/key references, verification docs.
- **Automated verification:** Storage-level encryption verification, key rotation/recovery tests in disposable data, backup/restore test; no key values in test logs.
- **Priority / size:** P0 / M.
- **Definition of done:** Approved design is implemented and independently verified; protected user data is not destructively migrated without explicit approval.

### Workstream: API Contracts And Test Collections

#### DRAFT-33 — Keep Player OpenAPI aligned with implementation
- **Status / evidence:** READY — Contract/artifact preparation can proceed from the owner-selected proposal; gameplay implementation and full acceptance evidence remain incomplete.
- **Description:** Verify and maintain the existing Player Service OpenAPI contract as Player endpoints evolve.
- **Requirement/story IDs:** TR-07; related TR-02, TR-17.
- **Confirmed workstream owner / proposed task coordination:** Workstream A — IHEB (Player Service owner).
- **Dependencies:** DRAFT-02 and Player endpoint changes (inferred).
- **Proposed acceptance criteria:** Every implemented Player operation/request/response/error/auth behavior is represented; the contract does not claim unimplemented Gateway exposure or TLS; breaking changes are reviewed.
- **Expected components/files:** `docs/api/player-service.openapi.yaml` and Player API tests.
- **Automated verification:** OpenAPI parser/linter and contract assertions in CI; positive/negative examples validated.
- **Priority / size:** P1 / S.
- **Definition of done:** Player contract is valid, reviewed, and kept in parity with implementation.

#### DRAFT-34 — Add Player Bruno/Postman component collection
- **Status / evidence:** IN PROGRESS — Local-only Postman artifact (excluded from this documentation PR) implemented with nine requests and local structural/script checks; import and live execution BLOCKED on disposable HTTPS endpoint and controlled JWT fixtures. Independent QA recorded in the recovery audit.
- **Description:** Provide an importable JSON collection for Player Service component endpoint tests.
- **Requirement/story IDs:** TR-08, TR-09.
- **Confirmed workstream owner / proposed task coordination:** Workstream A — IHEB (Player Service owner).
- **Dependencies:** Player API contract DRAFT-33 and disposable Player dependencies (inferred).
- **Proposed acceptance criteria:** Collection covers valid authenticated profile provisioning plus invalid/missing identity and persistence/authorization errors; no real token or credential is committed.
- **Expected components/files:** `tests/collections/player-service.postman_collection.json` and `tests/collections/README.md`; blank committed fixture variables.
- **Automated verification:** Import/CLI execution against disposable Player Service; assert successful and error responses.
- **Priority / size:** P1 / S.
- **Definition of done:** Player collection imports and runs repeatably without committed secrets.

#### DRAFT-35 — Add Gateway integration collection
- **Status / evidence:** BACKLOG — Dependent implementation or full-scope verification is absent; existing Player-only evidence does not satisfy this task.
- **Description:** Test core cross-service workflows through the Gateway, without client-to-service or client-to-database bypass.
- **Requirement/story IDs:** TR-05, TR-08, TR-09, TR-11.
- **Confirmed workstream owner / proposed task coordination:** Workstream D — ASAD (Gateway/Vue owner; shared-platform coordination proposed), with Workstreams A–C supplying service fixtures/contracts.
- **Dependencies:** DRAFT-21, DRAFT-23, DRAFT-34, DRAFT-52, DRAFT-53, approved gameplay rules for gameplay paths (inferred).
- **Proposed acceptance criteria:** Valid core routes traverse Gateway; invalid token, invalid owner/resource, downstream error, duplicate operation, and unavailable service scenarios are tested; gameplay assertions are blocked until rules are approved.
- **Expected components/files:** `tests/integration/**`, Gateway contracts and disposable Compose profile.
- **Automated verification:** Bruno/Postman-compatible integration collection run in CI against disposable stack; assert no direct frontend/internal routes.
- **Priority / size:** P1 / M.
- **Definition of done:** Importable end-to-end collection passes valid and negative scenarios through Gateway.

### Workstream: Performance, CI And Documentation

#### DRAFT-36 — Add Gateway-only Locust performance suite
- **Status / evidence:** BACKLOG — Dependent implementation or full-scope verification is absent; existing Player-only evidence does not satisfy this task.
- **Description:** Build reproducible Locust scenarios for approved core workflows; target only the HTTPS Gateway.
- **Requirement/story IDs:** TR-13; supports RED core stories.
- **Confirmed workstream owner / proposed task coordination:** Workstream D — ASAD (Gateway/Vue owner; shared-platform coordination proposed).
- **Dependencies:** DRAFT-21, DRAFT-23, DRAFT-35 and approved gameplay/API scenarios (inferred).
- **Proposed acceptance criteria:** Locust targets only Gateway; workload, users/ramp-up/duration, test data, success criteria, and result format are documented; no internal service address is targeted.
- **Expected components/files:** `tests/performance/locustfile.py`, test config/docs, report output.
- **Automated verification:** Smoke profile in CI or scheduled/manual workflow; validate target host is Gateway and retain results.
- **Priority / size:** P1 / M.
- **Definition of done:** Reproducible Gateway-only smoke/load profile completes and results are reviewed; thresholds are proposed until approved.

#### DRAFT-37 — Extend CI and dependency analysis to all components
- **Status / evidence:** BACKLOG — Dependent implementation or full-scope verification is absent; existing Player-only evidence does not satisfy this task.
- **Description:** Expand the merged CI workflow to every implemented service, Gateway, frontend, tests, and exact dependency declarations; keep permissions and actions pinned.
- **Requirement/story IDs:** TR-04, TR-18, TR-21, TR-22.
- **Confirmed workstream owner / proposed task coordination:** Workstream A — IHEB (CI coordination), with service owners reviewing their checks and images.
- **Dependencies:** Language/build manifests for components (inferred).
- **Proposed acceptance criteria:** CI runs required build/tests/static/dependency checks for each implemented component; reports are retained; docs workflow copy remains exact; failures are visible with counts and outcome; no application credentials are required for ordinary PR checks.
- **Expected components/files:** `.github/workflows/ci.yml`, `docs/workflows/ci.yml`, all manifests/lockfiles, README.
- **Automated verification:** GitHub-hosted run across PR/push; actionlint; workflow-copy parity; dependency version/audit outputs.
- **Priority / size:** P1 / M.
- **Definition of done:** Each implemented component is covered by CI and resolved dependencies have documented exact/version-managed provenance.

#### DRAFT-38 — Add built-container vulnerability scanning
- **Status / evidence:** READY — Contract/artifact preparation can proceed from the owner-selected proposal; gameplay implementation and full acceptance evidence remain incomplete.
- **Description:** Scan each built service/Gateway/database-manager image and fail on critical/high severity findings per official requirement.
- **Requirement/story IDs:** TR-19; TR-18.
- **Confirmed workstream owner / proposed task coordination:** Workstream A — IHEB (CI coordination), with service owners reviewing their checks and images.
- **Dependencies:** Images/build contexts exist and CI can build them (inferred).
- **Proposed acceptance criteria:** Every project-built runtime image and every third-party runtime image in Compose (including PostgreSQL and the approved identity provider, if used) is scanned; image identity/digest and scanner database/date are recorded; critical/high findings fail the job; unresolved findings prevent completion and cannot be waived as professor-compliant.
- **Expected components/files:** `.github/workflows/ci.yml`, all project Dockerfiles, Compose image inventory, image build/test scripts, scan report artifacts.
- **Automated verification:** Scanner runs on built image artifacts; negative fixture or policy test confirms high/critical finding fails; report upload is tested.
- **Priority / size:** P0 / M.
- **Definition of done:** All produced images have successful scan evidence and no critical/high findings. Do not claim TR-19 covered by Trivy's current source filesystem scan.

#### DRAFT-39 — Complete README and run instructions
- **Status / evidence:** BACKLOG — Dependent implementation or full-scope verification is absent; existing Player-only evidence does not satisfy this task.
- **Description:** Keep public README aligned with the full implemented stack, actual clean-checkout setup, separate frontend start, CI, tests, and limitations.
- **Requirement/story IDs:** TR-03, TR-05, TR-21.
- **Confirmed workstream owner / proposed task coordination:** Workstream D — ASAD coordinates shared README; Workstreams A–C review their service instructions.
- **Dependencies:** Stable implementation and developer environment commands (inferred).
- **Proposed acceptance criteria:** Prerequisites/install/build/backend/test commands work from a clean checkout; frontend command is separate and uses only localhost HTTPS Gateway; secrets, TLS and incomplete features are accurately described.
- **Expected components/files:** `README.md`, service-specific setup docs.
- **Automated verification:** CI executes documented install/build/backend/main-test and separate frontend-launch commands from a clean checkout; link and command checks where practical.
- **Priority / size:** P1 / S.
- **Definition of done:** A new developer can follow instructions on a clean environment; no stale claims remain.

#### DRAFT-40 — Complete the mandatory story backlog and final report
- **Status / evidence:** BLOCKED — Approved gameplay/content, scoped security decision or required deployed environment is unavailable; see dependencies.
- **Description:** Produce the professor-required final report and document client-side logic assumptions using the official template.
- **Requirement/story IDs:** TR-06, TR-12.
- **Confirmed workstream owner / proposed task coordination:** Workstream A — IHEB coordinates report content; Workstreams B–D provide reviewed service evidence.
- **Dependencies:** Official report template must be supplied (inferred/blocked); verified implementation/test evidence (inferred). DRAFT-01 handles backlog completion separately.
- **Proposed acceptance criteria:** Final report uses the professor-provided template and records client-side assumptions, architecture, tests, results, limitations, and evidence without claiming unsupported compliance.
- **Expected components/files:** Final report PDF in the approved submission location and references to verified evidence.
- **Automated verification:** PDF existence/format checks; manual rubric review against professor template.
- **Priority / size:** P0 / M.
- **Definition of done:** Team and QA review the report against the supplied template; no missing-template assumptions are fabricated.

## Additional PR-Sized Issues

These split previously broad work into one-owner PRs. Dependencies remain inferred unless verified against the Project backlog and approved specifications.

#### DRAFT-41 — Define encounter lifecycle, termination, and contingencies
- **Status / evidence:** BLOCKED — Complete owner-selected v1.0 rules are available; coordinator approval is complete; required implementation/runtime evidence and engineering dependencies remain pending.
- **Description:** Define and implement the approved encounter lifecycle, termination conditions, and contingency handling as a separate backend increment.
- **Requirement/story IDs:** RED US-18, US-19; TR-11.
- **Confirmed workstream owner / proposed task coordination:** Workstream C — KUMAR (Encounter Service owner).
- **Dependencies:** DRAFT-01 coordinator v1.0 approval (complete 2026-11-10) and DRAFT-02 lifecycle/contract design (inferred). Agree the lifecycle before admission implementation.
- **Proposed acceptance criteria:** Enforce one OPEN sighting and one admitted encounter awaiting result. Reject invalid transitions; infrastructure failure is not Rebuff. Result+intent commit assigns the next contiguous player resultSeq and releases the gameplay gate; pending reward delivery must not block new gameplay. Every result including zero/no-capture enters ordered Collection/Player settlement. Separate gameplay completion from receipt reconciliation and retain repair state.
- **Expected components/files:** Encounter lifecycle/domain service, migration if required, OpenAPI and Encounter tests.
- **Automated verification:** Positive transition path; each prohibited transition; termination cases; contingency/failure path; consistency after retry.
- **Priority / size:** P1 / M.
- **Definition of done:** Approved lifecycle is implemented server-side and all allowed/denied transitions and contingencies have tests.

#### DRAFT-42 — Enable TLS for Player Service and its database connection
- **Status / evidence:** BACKLOG — Dependent implementation or full-scope verification is absent; existing Player-only evidence does not satisfy this task.
- **Description:** Configure the Player Service TLS listener and TLS-verified PostgreSQL connection according to the approved certificate/trust design.
- **Requirement/story IDs:** TR-02, TR-15, TR-17.
- **Confirmed workstream owner / proposed task coordination:** Workstream A — IHEB (Player Service owner); Workstream D — ASAD reviews shared certificate provisioning.
- **Dependencies:** DRAFT-29 certificate/trust design and approved Player deployment profile (inferred); independent Player TLS verification does not require Gateway TLS to be complete.
- **Proposed acceptance criteria:** Required Player-facing/internal API transport and JDBC database transport use verified TLS; invalid, expired, wrong-host, or untrusted certificates fail closed; JWT validation remains enabled.
- **Expected components/files:** `services/player-service/**`, Player Compose configuration, certificate references, Player TLS tests.
- **Automated verification:** Valid TLS connection; negative trust/hostname/expiry checks for the HTTP and JDBC hops; no private key committed.
- **Priority / size:** P0 / M.
- **Definition of done:** Player HTTP and database hops have independently verified TLS behavior and secrets remain external.

#### DRAFT-43 — Enable TLS for Collection Service and its database
- **Status / evidence:** BLOCKED — Approved gameplay/content, scoped security decision or required deployed environment is unavailable; see dependencies.
- **Description:** Configure Collection Service transport and its owned PostgreSQL connection for verified TLS.
- **Requirement/story IDs:** TR-02, TR-15, TR-17.
- **Confirmed workstream owner / proposed task coordination:** Workstream B — YOUNES (Collection Service owner); Workstream D — ASAD reviews certificate provisioning.
- **Dependencies:** DRAFT-29 and the Collection service/database skeleton (inferred).
- **Proposed acceptance criteria:** Collection endpoints and JDBC connection verify the intended certificate identity; untrusted/expired/wrong-host certificates fail; no cross-service database access is introduced.
- **Expected components/files:** `services/collection-service/**`, Collection DB config, certificate references, TLS tests.
- **Automated verification:** Valid API/DB TLS connections and negative trust/hostname/expiry cases.
- **Priority / size:** P1 / M.
- **Definition of done:** Collection transport is TLS-verified and database ownership remains Collection-only.

#### DRAFT-44 — Enable TLS for Encounter Service and its database
- **Status / evidence:** BLOCKED — Approved gameplay/content, scoped security decision or required deployed environment is unavailable; see dependencies.
- **Description:** Configure Encounter Service transport and its owned PostgreSQL connection for verified TLS.
- **Requirement/story IDs:** TR-02, TR-15, TR-17.
- **Confirmed workstream owner / proposed task coordination:** Workstream C — KUMAR (Encounter Service owner); Workstream D — ASAD reviews certificate provisioning.
- **Dependencies:** DRAFT-29 and the Encounter service/database skeleton (inferred).
- **Proposed acceptance criteria:** Encounter endpoints and JDBC connection verify the intended certificate identity; untrusted/expired/wrong-host certificates fail; service calls do not bypass TLS.
- **Expected components/files:** `services/encounter-service/**`, Encounter DB config, certificate references, TLS tests.
- **Automated verification:** Valid API/DB TLS connections and negative trust/hostname/expiry cases.
- **Priority / size:** P1 / M.
- **Definition of done:** Encounter transport is TLS-verified and database ownership remains Encounter-only.

#### DRAFT-45 — Verify TLS on every inter-service call
- **Status / evidence:** BLOCKED — Approved gameplay/content, scoped security decision or required deployed environment is unavailable; see dependencies.
- **Description:** Configure and test all Gateway-to-service and service-to-service client hops using verified TLS; maintain a reviewed hop inventory.
- **Requirement/story IDs:** TR-02, TR-11, TR-15, TR-17.
- **Confirmed workstream owner / proposed task coordination:** Workstream D — ASAD (Gateway/Vue owner; shared-platform coordination proposed), with Workstreams A–C implementing client trust in their service modules.
- **Dependencies:** DRAFT-29, DRAFT-30, DRAFT-42–DRAFT-44 and approved service API paths (inferred).
- **Proposed acceptance criteria:** Every required communication hop is listed and uses TLS with hostname/chain validation; untrusted or expired peer certificates fail; business communication does not depend on frontend requests.
- **Expected components/files:** Gateway and service HTTP clients, trust configuration, `compose.yaml`, hop tests/documentation.
- **Automated verification:** Positive and negative certificate tests for each hop in the inventory; static/config check rejects plain-HTTP protected endpoints.
- **Priority / size:** P1 / M.
- **Definition of done:** Hop inventory is fully tested and no insecure fallback or frontend-mediated service communication exists.

#### DRAFT-46 — Register Collection Service and database in Compose
- **Status / evidence:** BACKLOG — Dependent implementation or full-scope verification is absent; existing Player-only evidence does not satisfy this task.
- **Description:** Add only the Collection-owned PostgreSQL, migration/readiness, and non-root Collection container to the shared Compose stack.
- **Requirement/story IDs:** TR-01, TR-02, TR-14.
- **Confirmed workstream owner / proposed task coordination:** Workstream D — ASAD (proposed Compose registration coordinator; editor agreed per change); Workstream B — YOUNES owns service files and reviews registration.
- **Dependencies:** Collection service image, migrations, and health/readiness contracts (inferred).
- **Proposed acceptance criteria:** Collection service starts after its database/migration readiness; no host DB port is exposed; its credentials cannot access another service database; container runs non-root.
- **Expected components/files:** `compose.yaml`, `services/collection-service/Dockerfile`, Collection migrations and health check.
- **Automated verification:** Compose config, isolated startup, health/readiness, DB ownership/credential denial, runtime UID assertion.
- **Priority / size:** P1 / M.
- **Definition of done:** Collection is independently deployable in Compose with service-owned persistence and negative boundary checks.

#### DRAFT-47 — Register Encounter Service and database in Compose
- **Status / evidence:** BACKLOG — Dependent implementation or full-scope verification is absent; existing Player-only evidence does not satisfy this task.
- **Description:** Add only the Encounter-owned PostgreSQL, migration/readiness, and non-root Encounter container to the shared Compose stack.
- **Requirement/story IDs:** TR-01, TR-02, TR-14.
- **Confirmed workstream owner / proposed task coordination:** Workstream D — ASAD (proposed Compose registration coordinator; editor agreed per change); Workstream C — KUMAR owns service files and reviews registration.
- **Dependencies:** Encounter image, migrations, and health/readiness contracts (inferred).
- **Proposed acceptance criteria:** Encounter service starts after its database/migration readiness; no host DB port is exposed; its credentials cannot access another service database; container runs non-root.
- **Expected components/files:** `compose.yaml`, `services/encounter-service/Dockerfile`, Encounter migrations and health check.
- **Automated verification:** Compose config, isolated startup, health/readiness, DB ownership/credential denial, runtime UID assertion.
- **Priority / size:** P1 / M.
- **Definition of done:** Encounter is independently deployable in Compose with service-owned persistence and negative boundary checks.

#### DRAFT-48 — Register Gateway and approved identity provider in Compose
- **Status / evidence:** BACKLOG — Dependent implementation or full-scope verification is absent; existing Player-only evidence does not satisfy this task.
- **Description:** Add Gateway and the team-approved OAuth2/OIDC provider to the backend Compose deployment without exposing internal service ports.
- **Requirement/story IDs:** TR-01, TR-05, TR-14, TR-17.
- **Confirmed workstream owner / proposed task coordination:** Workstream D — ASAD (Gateway/Vue owner; shared-platform coordination proposed).
- **Dependencies:** DRAFT-21–DRAFT-23; provider choice remains proposed until approved (inferred).
- **Proposed acceptance criteria:** Gateway is the external entry point; frontend remains outside the backend network; identity-provider service is non-root and has no committed secrets; internal services are not host-published.
- **Expected components/files:** `compose.yaml`, `gateway/**`, approved `infrastructure/keycloak/**` (if selected), health checks.
- **Automated verification:** Compose config/startup, route/issuer discovery tests, negative access to internal service ports, runtime UID assertion.
- **Priority / size:** P0 / M.
- **Definition of done:** Approved provider and Gateway compose together without violating network or credential boundaries.

#### DRAFT-49 — Add Collection OpenAPI contract
- **Status / evidence:** READY — Contract drafting can proceed from owner-selected v1.0; implementation and runtime acceptance remain blocked on team approval and service delivery.
- **Description:** Prepare versioned Collection OpenAPI contracts for the proposed species-unlock, single-team, starter/snapshot and actual capture-receipt semantics; verify against implementation when delivered.
- **Requirement/story IDs:** TR-02, TR-07, TR-09.
- **Confirmed workstream owner / proposed task coordination:** Workstream B — YOUNES (Collection Service owner).
- **Dependencies:** DRAFT-02 and the complete owner-selected v1.0 contract proposal (inferred); coordinator approval complete; scoped gameplay implementation permitted, provider runtime parity before task completion.
- **Proposed acceptance criteria:** Species IDs, one entry per player/species, one ordered team, exact starter grant, CaptureCommand/CollectionReceipt/entitlement and replay/errors are explicit. Do not publish instance-based ownership or infer max-Bond bonus from an old snapshot. Runtime parity remains separately verified.
- **Expected components/files:** `docs/api/collection-service.openapi.yaml`.
- **Automated verification:** OpenAPI parser/linter and contract tests against valid/invalid endpoints.
- **Priority / size:** P1 / S.
- **Definition of done:** Collection spec validates and is reviewed against service implementation.

#### DRAFT-50 — Add Encounter OpenAPI contract
- **Status / evidence:** READY — Contract drafting can proceed from owner-selected v1.0; implementation and runtime acceptance remain blocked on team approval and service delivery.
- **Description:** Prepare versioned Encounter OpenAPI contracts for sightings, admitted operation, immutable result/history and ordered settlement; verify against implementation when delivered.
- **Requirement/story IDs:** TR-02, TR-07, TR-09.
- **Confirmed workstream owner / proposed task coordination:** Workstream C — KUMAR (Encounter Service owner).
- **Dependencies:** DRAFT-02 and the complete owner-selected v1.0 contract proposal (inferred); agree provider/consumer contracts before implementation, not after a completed cyclic reward workflow.
- **Proposed acceptance criteria:** Document tier/sighting and snapshot admission, raw versus Steadfast-effective outcomes, immutable policy/result digest scope, per-player resultSeq, pending settlement projection and trusted Collection receipt references. No client-authored results/bonus amounts; gameplay gate releases at result commit, not reconciliation.
- **Expected components/files:** `docs/api/encounter-service.openapi.yaml`.
- **Automated verification:** OpenAPI parser/linter and contract tests for valid/invalid operations.
- **Priority / size:** P1 / S.
- **Definition of done:** Encounter spec validates and is reviewed against implementation.

#### DRAFT-51 — Add Gateway OpenAPI contract
- **Status / evidence:** BACKLOG — Dependent implementation or full-scope verification is absent; existing Player-only evidence does not satisfy this task.
- **Description:** Specify the Gateway's external REST surface, routing, authentication, and error responses.
- **Requirement/story IDs:** TR-05, TR-07, TR-17.
- **Confirmed workstream owner / proposed task coordination:** Workstream D — ASAD (Gateway/Vue owner; shared-platform coordination proposed).
- **Dependencies:** DRAFT-02, DRAFT-21, and approved public API composition (inferred).
- **Proposed acceptance criteria:** Only Gateway-exposed operations are documented; internal service endpoints are not presented as public; authentication and errors match the deployed behavior.
- **Expected components/files:** `docs/api/gateway.openapi.yaml`.
- **Automated verification:** OpenAPI parser/linter; Gateway contract tests for valid routes, unauthorized requests, unknown route and upstream error.
- **Priority / size:** P1 / S.
- **Definition of done:** External contract is validated and matches the Gateway implementation.

#### DRAFT-52 — Add Collection Bruno/Postman component collection
- **Status / evidence:** BACKLOG — Dependent implementation or full-scope verification is absent; existing Player-only evidence does not satisfy this task.
- **Description:** Add an importable Collection API JSON collection for implemented valid/error endpoint behavior.
- **Requirement/story IDs:** TR-08, TR-09.
- **Confirmed workstream owner / proposed task coordination:** Workstream B — YOUNES (Collection Service owner).
- **Dependencies:** DRAFT-49 and disposable Collection component environment (inferred).
- **Proposed acceptance criteria:** Collection tests valid calls and invalid input, ownership, and rule cases that are approved; no credentials are committed.
- **Expected components/files:** `tests/component/collection-service/**` JSON collection and safe environment template.
- **Automated verification:** Bruno/Postman-compatible CLI import/run against disposable Collection dependencies.
- **Priority / size:** P1 / S.
- **Definition of done:** Collection component collection imports and passes positive/negative requests.

#### DRAFT-53 — Add Encounter Bruno/Postman component collection
- **Status / evidence:** BACKLOG — Dependent implementation or full-scope verification is absent; existing Player-only evidence does not satisfy this task.
- **Description:** Add an importable Encounter API JSON collection for implemented valid/error endpoint behavior.
- **Requirement/story IDs:** TR-08, TR-09.
- **Confirmed workstream owner / proposed task coordination:** Workstream C — KUMAR (Encounter Service owner).
- **Dependencies:** DRAFT-50 and disposable Encounter component environment (inferred).
- **Proposed acceptance criteria:** Collection tests valid calls and invalid ownership/reference/lifecycle inputs; gameplay cases run only when their rules are approved; no credentials are committed.
- **Expected components/files:** `tests/component/encounter-service/**` JSON collection and safe environment template.
- **Automated verification:** Bruno/Postman-compatible CLI import/run against disposable Encounter dependencies.
- **Priority / size:** P1 / S.
- **Definition of done:** Encounter component collection imports and passes positive/negative requests.

#### DRAFT-54 — Verify disposable backup, restore and saved-state integrity
- **Description:** Define and execute a service-owned backup/restore rehearsal using synthetic data in an isolated disposable stack; verify restored collection, history and progress consistency. Never restore into existing user databases.
- **Status / evidence:** BACKLOG — No backup/restore script or executed restoration evidence exists; schema and rule-dependent consistency checks await approved contracts.
- **Requirement/story IDs:** YELLOW US-25; TR-02, TR-11, TR-16.
- **Confirmed workstream owner / proposed task coordination:** Workstream A — IHEB (integration), with Workstreams B/C reviewing owned data and D coordinating disposable infrastructure; human workstream owners confirmed; task coordination proposed.
- **Dependencies:** DRAFT-02, DRAFT-27 and implemented service-owned schemas (all inferred); approved gameplay rules for outcome/reward invariants.
- **Proposed acceptance criteria:** Restore synthetic service-owned state into fresh disposable databases and reconcile immutable results/intents, Collection actual receipts/entitlements, Player total-settlement receipts and sequence cursors. Detect inconsistent old receipts before replay; preserve ownership and avoid duplicate base/bonus Standing. Reject corrupt/incomplete backups, modify no user data/volumes, and document recovery limits.
- **Expected components/files:** `tests/integration/` recovery scripts; `docs/operations/` recovery procedure; test-only Compose configuration.
- **Automated verification:** Create synthetic state, back up, restore into fresh isolated databases and compare records/invariants; test a missing/corrupt backup and deny unauthorized state mutation.
- **Priority / size:** P2 / M.
- **Definition of done:** Independent QA verifies positive and negative recovery evidence against US-25; encryption alone is not treated as protection against loss or tampering.

## Mandatory Story Coverage

Every official RED/YELLOW story maps to at least one draft issue:

| Story | Draft issue |
|---|---|
| RED US-01, US-02 | DRAFT-05, DRAFT-22, DRAFT-23 |
| RED US-03 | DRAFT-06 |
| RED US-06 | DRAFT-10 |
| RED US-09 | DRAFT-11 |
| RED US-10, US-11 | DRAFT-08, DRAFT-09 |
| RED US-12 | DRAFT-12 |
| RED US-14, US-15, US-16 | DRAFT-13, DRAFT-14 |
| RED US-17, US-18, US-19, US-20 | DRAFT-15–DRAFT-18 |
| RED US-23, US-24 | DRAFT-19, DRAFT-20 |
| RED US-28 | DRAFT-24–DRAFT-26 |
| YELLOW US-05 | DRAFT-07, DRAFT-22, DRAFT-23 |
| YELLOW US-25 | DRAFT-07, DRAFT-12, DRAFT-27, DRAFT-32, DRAFT-54 |

GREEN stories are not professor-mandatory. Owner-selected US-08 (one-time Charter) and US-13 (duplicate-driven Bond progression) are coordinator-approved v1.0 scope, mapped to existing DRAFT-06 and DRAFT-12. US-04, US-07, US-21, US-22, US-26 and US-27 remain outside v1.0. Their optional status never changes the twenty mandatory RED/YELLOW stories.

## Technical Requirement Coverage

This is a planning crosswalk, not implementation verification. The owner-selected rulebook has document/mathematical QA; its team approval and runtime verification remain separate. TR identifiers are local paraphrases of the official PDF; every dependency and task criterion remains proposed/inferred as labeled above.

| Requirement | Draft tasks |
|---|---|
| TR-01 | DRAFT-04, DRAFT-27, DRAFT-46, DRAFT-47, DRAFT-48 |
| TR-02 | DRAFT-02, DRAFT-27, DRAFT-42, DRAFT-43, DRAFT-44, DRAFT-46, DRAFT-47 |
| TR-03 | DRAFT-39 |
| TR-04 | DRAFT-37 |
| TR-05 | DRAFT-21, DRAFT-24, DRAFT-25, DRAFT-26, DRAFT-39 |
| TR-06 | DRAFT-40 |
| TR-07 | DRAFT-21, DRAFT-33, DRAFT-49, DRAFT-50, DRAFT-51 |
| TR-08 | DRAFT-34, DRAFT-35, DRAFT-52, DRAFT-53 |
| TR-09 | DRAFT-07, DRAFT-34, DRAFT-35, DRAFT-52, DRAFT-53 |
| TR-10 | DRAFT-02, DRAFT-03 |
| TR-11 | DRAFT-02, DRAFT-12, DRAFT-16, DRAFT-17, DRAFT-18, DRAFT-41, DRAFT-54 |
| TR-12 | DRAFT-40 |
| TR-13 | DRAFT-36 |
| TR-14 | DRAFT-28 |
| TR-15 | DRAFT-29, DRAFT-30, DRAFT-42, DRAFT-43, DRAFT-44, DRAFT-45 |
| TR-16 | DRAFT-31, DRAFT-32, DRAFT-54 |
| TR-17 | DRAFT-05, DRAFT-07, DRAFT-22, DRAFT-23 |
| TR-18 | DRAFT-37, DRAFT-38 |
| TR-19 | DRAFT-38 |
| TR-20 | DRAFT-01 |
| TR-21 | DRAFT-37, DRAFT-39 |
| TR-22 | DRAFT-37 |

## Inferred Critical Path

Source/rule clarification (01) and contracts (02) → service slices (05–20,41) → Compose registration and TLS/authentication (22,23,27–30,42–48) → component/integration collections (34,35,52,53) → Gateway user journeys and Locust (24–26,36) → complete security/recovery evidence (37,38,54) → clean-checkout verification and final template report (39,40). Independent contract, trust, Player collection and image-scan preparation may proceed now that coordinator gameplay approval is recorded. This sequencing is inferred, not a professor-issued dependency graph.

## Proposed Labels

These labels are **proposed** and should be created only after backlog review:

- Workstream: `service:player`, `service:collection`, `service:encounter`, `service:gateway`, `service:frontend`, `service:platform`, `service:testing`, `service:docs`.
- Priority: `priority:P0`, `priority:P1`, `priority:P2`, `priority:P3`.
- State: `status:blocked`, `status:ready`, `status:in-progress`, `status:review`, `status:done`.
- Requirement category: `req:RED`, `req:YELLOW`, `req:technical`, `req:proposed-criteria`, `req:inferred-dependency`.
- Type: `type:feature`, `type:security`, `type:testing`, `type:documentation`, `type:decision`.

## Proposed Milestones

- `M0 — Authority and contracts`: DRAFT-01–DRAFT-03; review/approve the complete owner-selected rulebook and request the report template.
- `M1 — Deployment and security foundation`: DRAFT-04, DRAFT-21–DRAFT-23, DRAFT-27–DRAFT-33.
- `M2 — RED Player and Collection`: DRAFT-05–DRAFT-14 (rule-dependent issues remain blocked until authority is received).
- `M3 — RED Encounter and history`: DRAFT-15–DRAFT-20.
- `M4 — Core interface and test suites`: DRAFT-24–DRAFT-26, DRAFT-33–DRAFT-36.
- `M5 — YELLOW, hardening, and final evidence`: DRAFT-07, DRAFT-32, DRAFT-37–DRAFT-40.

Milestone assignment is proposed; resolve cross-milestone dependencies when issues are created. M0/M1 may run partly in parallel, but gameplay-specific acceptance remains blocked.

## Proposed Project Board

Create a GitHub Project board with **Backlog → Ready → In Progress → Review → Done**. Add fields for priority, workstream owner role, milestone, story IDs, TR IDs, dependency/blocker, and status. Do not create/configure the live Project or change repository permissions in this planning step.

## First Independently Actionable Work

- **Workstream A — IHEB — Player/integration:** DRAFT-34 can prepare the Player Postman artifact against the existing self-profile contract; execute it only against a disposable authenticated deployment. DRAFT-33 checks contract parity; DRAFT-02 integration-contract coordination and DRAFT-37/38 CI preparation belong to IHEB. DRAFT-06 local gameplay implementation is authorized; trusted reward settlement remains dependent on provider contracts.
- **Workstream B — YOUNES — Collection:** DRAFT-49 can draft species-unlock/snapshot/capture-receipt contracts from the complete owner-selected rulebook. DRAFT-08 implementation is coordinator-authorized; catalogue statistics and fixed starters are supplied, not missing.
- **Workstream C — KUMAR — Encounter:** DRAFT-50 and DRAFT-41 contract review can prepare the exact lifecycle, outcome and settlement semantics. DRAFT-15–20 implementation is coordinator-authorized; integration requires agreed provider contracts; formulas and rewards are already owner-selected.
- **Workstream D — ASAD — Gateway/frontend (shared-platform coordination proposed):** Review DRAFT-02 Gateway composition with IHEB; DRAFT-22 identity-policy review and DRAFT-29 trust design can proceed. Coordinate Gateway-image checks with IHEB's DRAFT-38 CI work. DRAFT-04 needs actual successful disposable networking/deployment evidence. Frontend belongs to this proposed workstream; human workstream ownership is confirmed.

Preparation does not make dependent implementation tasks READY or DONE. These activities are limited to known facts and explicit unresolved decisions.

## Critical Blockers And Decisions

1. Coordinator gameplay approval: COMPLETE on 2026-11-10. The complete v1.0 baseline authorizes scoped implementation; individual student review status remains unconfirmed. Provider contracts, service implementations and runtime verification remain separate engineering dependencies.
2. Professor final-report template: blocks TR-06 and final TR-12 report formatting.
3. Access Security/Security Analysis lab details and approved identity-provider decision: needed to settle OAuth2/JWT and security acceptance without assuming Keycloak is mandated.
4. Independent working Docker environment: required to verify Player migrator/App startup and then full Compose startup; the current Codespace bridge failure is not proof of repository defect.
5. Sensitive-data classification and key-management approval: blocks a defensible at-rest encryption implementation.
6. Redistribution permission for PDF/workbook: continue to exclude professor documents from Git publication unless permission is confirmed.

## GitHub Issue Draft Policy

See [team review](../team-review.md) for the documentation publication scope and current review instructions. This file contains proposed issue bodies only. Do not create live issues, assign individuals, create labels/milestones/projects, or change repository settings until the team has reviewed task boundaries, owner roles, official story wording, inferred dependencies, and blocked decisions. After review, create issues in small batches, link only verified dependency relations, and keep acceptance criteria tagged as proposed until approved.

## Coordinator gameplay approval — 2026-11-10

IHEB approved the complete [Hollow Parley v1.0 development baseline](../gameplay/hollow-parley-rules-v1-proposed.md). Gameplay implementation is no longer blocked by coordinator-level approval. Individual YOUNES/KUMAR/ASAD reviews remain unconfirmed. Historical missing-approval entries above are superseded on this date, not claims of implementation.

Ownership remains IHEB — Player/integration; YOUNES — Collection; KUMAR — Encounter; ASAD — Gateway/Vue. Player-local state/Charter/derived Rank may proceed. Reward settlement requires agreed Encounter result and trusted Collection receipt contracts; onboarding completion requires the Collection starter-grant provider. Track those technical dependencies separately. Numerical rule changes require a documented change proposal.
