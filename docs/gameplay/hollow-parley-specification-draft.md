# Hollow Parley Gameplay Specification Draft

**DRAFT — NOT YET APPROVED**  
Review date: 2026-11-08. Gameplay implementation: **BLOCKED pending recorded team approval**.

This document prepares decisions; it does not approve rules, implement gameplay, complete a mandatory story, or authorize Git publication. Missing numerical values are deliberately absent. Approval must identify an exact document revision and the completed decision records; approving the document's structure alone does not resolve its open rules.

## Authority and reading guide

| Label | Meaning and source |
|---|---|
| **OFFICIAL** | Professor's [functional requirements](../requirements/Monster_Tamer_Functional_Requirements.pdf), especially §§1–6, and mandatory RED/YELLOW stories in the workbook's **Project backlog** worksheet. The Realistic backlog is not authoritative. |
| **APPROVED PROJECT** | Existing three-service boundaries in `AGENTS.md` and [team handover](../team-handover.md); confirmed human ownership supplied by the owner. These do not approve gameplay mechanics. |
| **DISCUSSED — UNAPPROVED** | Owner-reported historical Hollow Parley concepts. No approved canonical gameplay rules have been located. |
| **PROPOSED** | Recommendations in this review, including observable criteria, API interactions, technical consistency protocol, and tests. They require review before becoming implementation rules. |
| **UNRESOLVED** | Decision register entries D01–D36. Each gives a question, alternatives, recommendation and effects on Collection and Encounter. All remain open. Numerical/content decisions require an actual approved value or complete content table; a placeholder is not a decision. |

Source inspection used the actual PDF and workbook, not only previous AI reports. The workbook supplies story statements/phases, without student acceptance-criteria or dependency columns. Section 17 therefore distinguishes official intent from **proposed derived acceptance criteria**. Local TR identifiers refer to [traceability](../requirements-traceability.md), not professor-issued IDs. Original professor documents remain excluded from Git publication pending redistribution permission.

**APPROVED PROJECT owners:** IHEB — Player, integration, authentication coordination, CI and project coordination; YOUNES — Collection, catalogue, ownership, Bonds and teams; KUMAR — Encounter, negotiation, results, rewards and history; ASAD — HTTPS Gateway, Keycloak integration and Vue. GitHub usernames are not inferred. Keycloak is a proposed provider choice in existing architecture records, not an official gameplay requirement or a completed deployment.

## 1. Game objective and player journey

**OFFICIAL — PDF §4:** support prepare → encounter → result → progress. Players register/log in, inspect a catalogue and their collection, form a valid owned team, select a wild encounter, obtain a success or failure result, and later inspect saved progress/history. Each monster has an image and at least two gameplay characteristics influencing encounters. Backend services own gameplay and service-to-service updates; Vue may present/compose API data but cannot decide outcomes or grant rewards.

**DISCUSSED — UNAPPROVED:** Hollow Parley replaces conventional battles with negotiation using Force, Cunning and Empathy. It names four outcomes: Accord, Flawless Accord, Truce and Rebuff.

**PROPOSED:** the objective is to expand useful team choices through successful negotiation and persistent progress. The mandatory journey has no campaign-ending condition, competitive mode or global victory condition unless the team explicitly adds one. A failed encounter must still have a valid terminal result/history entry. The final player-facing journey is: authenticate → finish backend onboarding → browse → prepare/validate → choose encounter → request start → observe authoritative result/effect status → review collection/progress/history. Pending infrastructure work is never presented as a gameplay loss.

**Decisions:** D01 (scope/objective), D18 (encounter lifecycle), D24 (outcome meaning). Supporting stories: all mandatory stories in section 17.

## 2. Player registration and initial monsters

**OFFICIAL:** US-01/02/03/05 and US-06 require account creation/login, protected persistent progress and an initial monster set that lets a new player build a first team. The PDF requires OAuth2/JWT and secure credential handling. It does not prescribe starter species, count, randomness, Charter effects or player starter selection.

**APPROVED PROJECT:** Player maps authenticated identity to its profile; Collection owns starter ownership. Existing profile provisioning is only a foundation, not complete registration or onboarding.

**PROPOSED:** after validated identity provisioning, backend onboarding asks Collection to apply the approved starter grant once for that player. A durable grant record and approved starter-policy version distinguish an empty collection from incomplete onboarding. Onboarding remains pending if Collection is unavailable; retries resume rather than duplicate. A client cannot submit arbitrary starter contents. No encounter starts until required onboarding is complete. A pre-approved starter policy must yield a valid first team under the approved composition rules.

**Decisions:** D02 (onboarding trigger/readiness), D03 (starter contents/selection), D30 (retry protocol), D36 (account lifecycle). Choosing a first monster is GREEN US-07 and is not silently included in mandatory US-06.

## 3. Species catalogue and characteristics

**OFFICIAL:** US-10/11 and PDF §4 require browsing all available monsters, an image per monster and at least two encounter-influencing gameplay characteristics. The catalogue is distinct from a player's owned collection (US-09).

**DISCUSSED — UNAPPROVED:** ten species, habitats and traits. No species names, images, numerical statistics or media rights have been supplied.

**PROPOSED:** Collection publishes versioned species definitions: stable species identity, display information, licensed image reference, approved attribute data and any approved habitat/trait references. Encounter consumes a server-validated immutable version, not client-provided species statistics. Catalogue identifiers and owned-monster identifiers are distinct if instance ownership is selected in D12. Removal/change policy must preserve historical interpretation.

**Decisions:** D04 (complete species/media table), D05 (content version/change policy), D06 (attribute representation). The species table must be completed and approved before catalogue gameplay content is implementable; this draft provides no invented species rows.

## 4. Force, Cunning and Empathy attributes

**DISCUSSED — UNAPPROVED:** Force, Cunning and Empathy are the proposed negotiation dimensions. Their names do not determine scale, dominance, aggregation, weights, costs or comparisons.

**PROPOSED:** retain all three as explicit server-side inputs if the team adopts this design. At least two characteristics must measurably influence reachable outcomes to satisfy the official minimum; storing/displaying unused numbers is insufficient. Content validation rejects undefined/non-finite/out-of-domain values after the domain is approved. A complete ruleset must specify how member attributes, Bonds, lead weighting, Charter, habitat and traits contribute, including operation order and rounding.

**Decisions:** D06 (scales/types), D07 (aggregation/lead), D08 (calculation/rounding). No numerical attribute formula is approved or provided here. Section 10 defines only the input/output stages to be filled by approved mathematics.

## 5. Charters and progression

**DISCUSSED — UNAPPROVED:** Drover, Wayfinder and Mediator; Standing-based progression; rank thresholds at 30 and 120. Rank names, starting values, equality behavior, increments, caps and Charter effects remain undefined.

**OFFICIAL:** persistent progress is mandatory; Charter choice/equivalent affiliation is GREEN US-08, not a RED/YELLOW obligation. A Charter feature must be explicitly scoped and documented if implemented. The professor does not mandate Standing, Rank or these numbers.

**APPROVED PROJECT:** Player owns any approved Charter, Standing and Rank state/rules. Encounter owns its authoritative earned-effect intent, not Player's tables.

**PROPOSED:** retain the discussed design for team review without making optional affiliation a prerequisite for basic registration. If progression is adopted, Player applies a verified encounter effect idempotently and returns the resulting authoritative state; Rank should be derived from the approved Standing rule or updated atomically with it. Rule changes must not silently reinterpret existing saved progress.

**Decisions:** D09 (Charter scope/selection/effects), D10 (Standing/Rank specification). No assumption is made about `>=` versus `>` at 30/120, zero or negative Standing, a default Charter, or a maximum Rank.

## 6. Monster habitats and traits

**DISCUSSED — UNAPPROVED:** habitats and special traits affect monsters. No habitat list, compatibility map, trait list, modifiers, stacking or priority rules are supplied.

**PROPOSED:** Collection owns catalogue metadata; Encounter evaluates only effects defined by the selected ruleset. Each effect must identify its condition, target, operation, interaction order and contribution to the result explanation. Prefer a small explicit table over executable client-supplied expressions. Historical encounters retain the definition version used.

**Decisions:** D11 (habitat/trait scope and exact rules), D08 (calculation order), D05 (versioning). Excluding effects from the first approved slice is an available scope choice if the mandatory minimum of influential characteristics is still met.

## 7. Collection ownership and Bonds

**OFFICIAL:** players view/use their own monsters and encounter-earned monsters are added to their collection (US-09/12/14); data must resist tampering or loss (US-25).

**DISCUSSED — UNAPPROVED:** Bonds range from 1 to 5. Initialization, update triggers, caps and gameplay influence are unknown. Monster improvement/customization is GREEN US-13; Bond progression must be explicitly accepted as additional scope if implemented.

**PROPOSED:** Collection is the authority for ownership and any Bonds. An owned entry records its owner, species, provenance and relevant approved mutable state. The team must decide between species-unlock and individual-instance ownership before defining team or capture contracts. Collection derives ownership from validated identity and trusted service commands; body-supplied owner IDs do not override the caller. Neither a normal player nor Encounter may arbitrarily set Bond values.

**Decisions:** D12 (ownership identity/duplicates), D13 (Bond scope/rules), D27 (capacity/duplicate awards), D36 (removal/account lifecycle). Trading, release and customization are not implied by basic collection viewing.

## 8. Team composition and validation

**OFFICIAL:** US-14/15/16 require creating and editing a team from owned monsters and knowing whether it satisfies the chosen documented rules; PDF §4 requires bounded size. The official source does not set the bound.

**DISCUSSED — UNAPPROVED:** up to three distinct owned species and a weighted lead monster.

**PROPOSED:** Collection validates team membership, ownership, composition and lead selection against the approved team-rules version. Saving an incomplete preparation state and starting with an invalid team are separate operations: if incomplete drafts are supported, they must be visibly invalid and unusable for encounters. Return stable machine-readable validation reasons suitable for Vue. Encounter performs fresh authoritative validation at admission and stores the agreed team snapshot/version; a UI validation result is insufficient proof.

**Decisions:** D14 (size/minimum/distinctness/lead), D15 (team storage/edit semantics), D16 (snapshot/concurrency policy), D07 (lead contribution). Empty teams, duplicate species/instances, unknown members, another player's members, deleted content and concurrent edits require explicit outcomes under those decisions.

## 9. Encounter generation and availability

**OFFICIAL:** US-17/18 and PDF §4 require viewing available encounters/characteristics and starting one with a selected valid team against a wild monster. Both success and failure must be possible. Encounter rules must define lifecycle, termination and contingencies.

**DISCUSSED — UNAPPROVED:** tier-based wild encounters. Tier count, tier content, availability, eligibility, generation and refresh rules are missing.

**PROPOSED:** Encounter owns sightings/availability and wild characteristics. A displayed encounter has a stable identity/version; start validates that it is still available to that player, accepts a valid team and fixes all resolution inputs. Suggested technical lifecycle: available offer → accepted operation → authoritative result recorded with effects pending → effects reconciled. Rejected admission is not a completed gameplay encounter. The exact gameplay termination rule remains D18; an accepted operation must not be silently deleted on timeout.

**PROPOSED:** prefer server-generated content with persisted inputs over regenerating a new random challenge on request retry. Whether offers are player-specific, shared or repeatable is open. Infrastructure failure before acceptance rejects/retries safely; after acceptance a durable operation resumes. No expiry interval, active-encounter limit or reroll cost is invented.

**Decisions:** D17 (content/tier/availability), D18 (lifecycle/termination/abandonment), D19 (randomness/refresh), D20 (eligibility/concurrency), D16 (snapshots). Escape is GREEN US-21; interactive actions are GREEN US-22 and require an explicit scope decision.

## 10. Negotiation calculations

**OFFICIAL:** selected team and monster characteristics affect the result; success and failure must both be reachable. The professor does not specify a battle, negotiation formula, turn count, difficulty distribution or outcome thresholds.

**PROPOSED computation pipeline — descriptive, not an approved equation:**

1. Validate the authenticated player, accepted encounter, approved ruleset and immutable team/wild inputs.
2. Read approved species attributes and approved Bond/Charter/habitat/trait inputs from authoritative versioned snapshots.
3. Apply the approved member aggregation and lead rule, then the approved modifiers in a specified order.
4. Construct the approved wild demands or comparison target. If randomness is adopted, use recorded server-controlled draws and distribution/version information; a retry cannot redraw.
5. Compare effective team characteristics with those demands using the approved normalization, rounding and boundary rules.
6. Classify exactly one gameplay outcome under the approved mutually exclusive/ordered predicates; compute a deterministic effect intent from that result.
7. Persist the inputs, explanation, outcome and effect intent before retryable delivery to other services.

Every stage must become an explicit pure function or content lookup once approved. No placeholder numeric constant, inequality, weighted sum, probability or rounding mode may be guessed. Given the same persisted inputs/rules/draws, re-evaluation must reproduce the result. A design review must demonstrate fixtures where distinct valid team characteristics can change an outcome and where valid play can both succeed and fail.

**Decisions:** D06–D08, D11, D13, D19, D21 (demand construction), D22 (comparisons), D23 (reproducibility/version migration), D24–D26 (outcome/effects).

## 11. Accord, Truce, Rebuff and Flawless Accord

**DISCUSSED — UNAPPROVED:** these four labels exist; their exact meaning is not approved. No outcome currently has an authorized predicate, success classification or reward.

| Label | Proposed meaning for review only | Unresolved contract |
|---|---|---|
| Accord | Successful negotiation meeting the ordinary success predicate | Exact predicate; whether capture occurs; effect schedule |
| Flawless Accord | Successful negotiation meeting a stricter predicate, evaluated before ordinary Accord if predicates overlap | Strictness, precedence, reachability and any extra effects |
| Truce | Non-hostile terminal result without an ordinary agreement | Whether it counts as success/failure; capture/progression consequences |
| Rebuff | Failed negotiation | Exact failure predicate; whether any penalties or consolation effects exist |

**PROPOSED:** use these labels only after D24 approves a total, unambiguous classification covering every admissible calculation result. Technical errors, cancellation before acceptance and effects-pending delivery are not additional gameplay outcomes. If Flawless Accord is included, its relation to Accord must be explicit rather than dependent on implementation branch order. Do not assume a Truce captures a monster or a Rebuff loses one.

**Decisions:** D24 (outcome truth table/precedence), D25 (success/failure classification), D18 (terminal states). Tests must cover every chosen label and threshold/tie case.

## 12. Capture and reward rules

**OFFICIAL:** US-12 requires encounter-earned/captured monsters to appear in the player's collection; PDF §4 permits completing encounters to award a new monster, with results and any changes saved consistently. This does not require every success to capture, any specific capture probability, or penalties on failure.

**PROPOSED:** the approved outcome/reward table is the sole authority for capture, Bond changes and Standing changes. Encounter creates effect intents from its persisted result; Collection validates authorized provenance and applies ownership/Bond effects; Player applies approved progression effects. The client never supplies an arbitrary result, reward quantity or new owner. A result may legitimately carry no award where the approved rule says so.

**UNRESOLVED required table:** for each included outcome and relevant tier/condition, supply capture eligibility/species, duplicate behavior, ownership effect, Bond recipients/change, Standing change, any penalty, and the exact ruleset version. Every field must be explicitly defined or explicitly “no effect”; blank does not mean zero. No numbers are populated by this draft.

**Decisions:** D26 (full effect schedule), D27 (duplicates/capacity), D28 (atomic local grants and provenance), D30–D32 (delivery/reconciliation). Retrying an award must not grant an extra monster or increment progress again.

## 13. Encounter history

**OFFICIAL:** US-20 requires enough result detail to understand the outcome and team involved; US-23/24 require owner-accessible prior encounters and details; US-03/25 require persistent protected state.

**PROPOSED:** Encounter retains an immutable authoritative record containing owner, encounter identity, wild and participating team snapshots, rules/content versions, approved relevant calculation inputs/explanation, outcome, time/order metadata and reward/effect status. Display changes to a current team or species must not rewrite the historical team used. Owner-scoped listing uses a stable deterministic order/pagination; detail distinguishes a recorded result from still-pending distributed effects. Avoid exposing secret generation material if it enables future prediction; retain restricted diagnostic material only as needed for reproduction.

**Decisions:** D29 (history fields/visibility/retention), D23 (replay/version policy), D32 (effect-status display), D36 (account lifecycle). Historical results cannot be edited through a player outcome-submission API. Loss recovery and integrity are treated in D35, not assumed from having a database.

## 14. Retry safety and idempotency

**APPROVED PROJECT:** cross-service rewards must be retry-safe; every service persists its own state. A shared database or client-controlled “finish reward” request would violate the boundaries.

**PROPOSED protocol:**

- Bind a start/onboarding key to authenticated player, operation type and canonical request fingerprint. Persist accepted operation identity before side effects; concurrent duplicates converge through durable uniqueness. Same key/same request returns the recorded operation; same key/different request is a conflict. Key reuse and retention are D30 decisions.
- Encounter commits its result and durable delivery intents in one local transaction. No call to another service is claimed to be part of that database transaction.
- Collection and Player authenticate the sending service, validate a versioned effect command and persist effect deduplication plus local state mutation atomically. A repeated effect returns the prior receipt. Distinct concurrent earned effects must use atomic approved transitions or optimistic concurrency so Standing/Bond changes are not lost through read-modify-write races; the approved gameplay operation is still defined by D10/D13/D26. An effect identifier binds owner, encounter/result version and effect kind; a changed payload for the same identity is rejected.
- Encounter records receipts and retries unacknowledged effects after timeouts/restarts. Lost acknowledgements do not create repeated effects. Local transactions give atomicity only inside each owner; remote delivery is at-least-once with deduplicated effects, not a promise of distributed exactly-once execution.
- A result with unacknowledged effects remains visible as pending; it is not declared fully reconciled. Permanent validation failures are surfaced for controlled reconciliation rather than discarded. A retry must not rerun negotiation, redraw randomness or grant starter state again.

**Decisions:** D28 (effect authorization/validation), D30 (keys/deduplication), D31 (delivery/backoff/retention), D32 (partial completion/recovery). Retry intervals, retention periods and capacity limits are not assigned numerical defaults here.

## 15. Collection–Encounter–Player API interactions

**APPROVED PROJECT boundaries:** Player owns profile/progression; Collection owns catalogue/ownership/Bonds/teams; Encounter owns availability/rules/results/history. All database access is service-local. Vue runs outside Compose and calls only the HTTPS Gateway; backend orchestration cannot rely on a browser relaying service decisions. All service communication uses TLS and authenticated/authorized contracts.

**PROPOSED operations — semantic names, not approved URL/DTO contracts:**

| Caller → owner | Operation and minimum purpose | Required trust and consistency |
|---|---|---|
| Gateway → Player | Provision/read the authenticated profile and approved onboarding/progression status | Validated identity; no body-controlled identity substitution |
| Backend onboarding coordinator → Collection | Apply approved starter policy and query completion | Durable player/policy grant identity; no player-chosen arbitrary grant |
| Gateway → Collection | Browse catalogue/own collection; prepare/edit/validate own team | Derive owner from identity; validate versioned content and team rules |
| Gateway → Encounter | List offers; start selected offer/team; read own operation/result/history | Server admission checks; idempotency key/fingerprint; reject arbitrary result/reward fields |
| Encounter → Collection | Validate selected owned team and obtain versioned resolution inputs | Service authorization plus player context; snapshot/concurrency policy D16 |
| Encounter → Player | Obtain approved eligibility/progression/Charter inputs, where rules need them | Minimal response and version; no Player database access |
| Encounter → Collection | Apply approved collection/Bond effect from persisted result | Authenticated trusted effect identity/provenance; atomic local deduplication |
| Encounter → Player | Apply approved progression effect from persisted result | Authenticated trusted effect identity/provenance; atomic local deduplication |
| Collection/Player → Encounter, as responses | Return durable application receipts to the caller | Responses to delivery calls; no synchronous callback chain or shared transaction |

**PROPOSED sequence:** establish profile/onboarding readiness → Encounter accepts a start and validates authoritative Collection/Player inputs → persist frozen inputs → resolve/persist result plus effect intents → deliver to Collection and Player → persist receipts/reconcile → Gateway reads owner-scoped state. During remote outage, accepted durable work remains pending. D16 decides how the validation-to-acceptance race is closed; a snapshot recommendation alone is not an atomic cross-service read.

**Inferred backlog dependencies, not professor-provided links:** DRAFT-01/02 settle authority/contracts; DRAFT-08/09/49 provide catalogue contracts; DRAFT-10/11 provide owned state; DRAFT-13/14 provide teams/validation. These precede the relevant DRAFT-15/16/17/41 encounter slices. DRAFT-12 consumes an approved result/effect contract, not a completed client workflow. DRAFT-18/19/20 expose persisted results/history. Player effects require approved DRAFT-06 progression contracts; identity/TLS dependencies include DRAFT-05/22/23/29/42–45. DRAFT-34/35/52/53 verify contracts; DRAFT-54 verifies recovery. Contract-first work can break planning cycles between rewards and resolution without changing service boundaries.

**Inferred story prerequisites for planning (PROPOSED, not official links):**

| Story group | Proposed prerequisite story IDs or explicit none |
|---|---|
| US-01, US-10 | None identified for account creation or catalogue capability itself; shared security/content infrastructure still applies. Public versus authenticated catalogue access is D33. |
| US-02 | US-01 for an existing registered identity. |
| US-06, US-09 | US-01/02 for player-bound onboarding and collection access; US-09 need not wait for reward implementation. |
| US-11 | US-10 for an available catalogue definition; encounter calculations are needed to verify actual characteristic influence. |
| US-14, US-15, US-16 | US-09 for owned members; US-15/16 additionally depend on US-14's saved team contract. |
| US-17 | US-01/02 where offers are player-scoped under D17; no requirement to complete an encounter before listing offers. |
| US-18, US-19 | US-18 consumes US-16/17; US-19 consumes an accepted US-18 operation and approved rules. |
| US-12, US-20 | US-19 for authoritative result/effect facts; US-12 does not depend on a frontend US-20 read. |
| US-23, US-24 | US-19/20 result schema; US-24 consumes the historical record exposed by US-23, without requiring that listing be called first. |
| US-03, US-05, US-25 | US-01 identity; test each implemented state-producing story for persistence/protection. These are cross-cutting obligations, not reasons to postpone security until gameplay is complete. |
| US-28 | Implemented core API contracts from the above stories; backend remains independently usable. |

These are capability/contract prerequisites, not a requirement to finish whole stories sequentially. Provider/consumer contracts can be agreed before either implementation, avoiding a circular reward-versus-resolution plan.

**Decisions:** D02 (onboarding coordinator), D16 (snapshots), D20 (eligibility), D28/D33/D34 (service trust/contracts/errors), D30–D32 (delivery). Detailed routes, schemas and field ownership are proposed separately in OpenAPI after these semantics are approved.

## 16. Edge cases and abuse prevention

**OFFICIAL:** input sanitization, OAuth2/JWT, TLS, protected sensitive data, fraud mitigation and consistent persistent results are required. These are necessary controls, not evidence they are deployed.

**PROPOSED review cases:**

| Case | Recommended behavior for approval | Decisions |
|---|---|---|
| Missing/invalid JWT, forged owner, other player's team/history | Reject before disclosure/mutation; service-to-service authority is not implied by a player token | D28, D33, D34 |
| Unknown species, invalid team, empty draft, malformed numbers | Return documented validation error; do not consume an encounter or generate a gameplay loss | D04, D06, D14, D15, D34 |
| Team/content/progression changed after browsing | Revalidate at admission using approved versions; freeze accepted resolution inputs | D05, D16, D20, D23 |
| Same start submitted concurrently or retried after timeout | Return same durable operation for same key/payload; reject conflicting reuse | D20, D30 |
| Changed client seed/outcome/reward/Bond/Standing | Treat client fields as untrusted; reject unsupported control fields according to contract | D19, D26, D28, D34 |
| Offer refresh, rerolls, parallel encounters or repeated farming | Enforce explicitly approved visibility/repeatability/eligibility rules; no invented cooldown or quota | D17–D20, D27 |
| Overflow, non-finite values, ties or impossible content | Reject invalid configuration; exact safe domain and comparisons must be approved | D06, D08, D21, D22 |
| Crash before/after result commit or remote application/receipt | Resume durable operation/effect delivery; do not re-resolve or double-grant | D23, D28, D30–D32 |
| Capacity reached, duplicate capture, account/content removed | Use approved award/lifecycle policy; preserve integrity and expose unresolved effects | D05, D27, D32, D36 |
| Save loss or tampering | Enforce owner/service authorization, constraints and restricted writes; restore disposable backup and reconcile integrity under tested procedure | D28, D35, D36 |

Numeric rate limits, concurrency limits, payload bounds and retry budgets remain D20/D31/D34 decisions; omission is not permission for unbounded production use. No destructive data migration or live-data recovery is authorized by this draft.

## 17. Mandatory acceptance criteria derived from official stories

**OFFICIAL source coverage:** 18 RED and 2 YELLOW stories in Project backlog. These are mandatory capabilities, while the Given/When/Then wording below is **PROPOSED student acceptance criteria**, not text supplied or already approved by the professor. All gameplay-dependent expectations remain blocked on their linked decisions. “Approved” in a proposed test describes a future fixture prerequisite, not current approval. The checks below require corresponding negative/ownership/persistence cases in section 18.

| Story / phase / worksheet row | Official intent (paraphrase) | Proposed observable Given / When / Then criterion | Decisions / test |
|---|---|---|---|
| US-01 / RED / 5 | Create an account associated with progress | Given a new identity, when approved registration completes, then one protected profile is associated with it and onboarding status is observable; failed registration cannot impersonate an existing identity. | D02, D33, D36 / T01 |
| US-02 / RED / 6 | Log in to continue playing | Given an existing account, when valid login succeeds, then the Gateway grants access to that identity's game; invalid credentials/tokens do not grant access. | D33 / T02 |
| US-03 / RED / 7 | Return to saved progress | Given a completed approved state change, when the player returns after service restart/login, then their saved collection/progress/history remains available without duplication. | D23, D30–D32, D35 / T03 |
| US-05 / YELLOW / 9 | Protect account data against unauthorized access/change | Given players with separate identities, when either changes resource identifiers or token claims, then unauthorized reads/writes are rejected without mutation. | D28, D33–D36 / T04 |
| US-06 / RED / 10 | Receive an initial set to build a first team | Given approved starter/team policies, when onboarding finishes or is retried, then exactly that initial collection exists and can form a valid first team. | D02, D03, D12, D14, D30 / T05 |
| US-09 / RED / 13 | View owned monsters | Given persisted ownership, when a player lists their collection, then only their entries and approved Bond data, if included, are returned. | D12, D13, D34 / T06 |
| US-10 / RED / 14 | Browse available monster catalogue | Given an approved catalogue version, when browsing, then every available species is discoverable using the documented query contract. | D04, D05, D34 / T07 |
| US-11 / RED / 15 | View a monster image and useful characteristics | Given an available species, when viewing its details, then its image and at least two characteristics that actually affect encounters are available. | D04, D06–D08, D11 / T08 |
| US-12 / RED / 16 | Add an earned/captured monster to the collection | Given a persisted result entitled to an award, when backend effect processing completes or retries, then the approved ownership change appears once and cannot be forged by a player. | D24–D28, D30–D32 / T09 |
| US-14 / RED / 18 | Create a team from owned monsters | Given approved owned entries and team rules, when creating a valid team, then Collection persists it for that owner and exposes its validity. | D12, D14, D15 / T10 |
| US-15 / RED / 19 | Replace/remove team members before encounter | Given an owned preparation team, when replacing/removing members, then the saved membership/validity updates under approved edit rules without rewriting past encounters. | D14–D16, D29 / T11 |
| US-16 / RED / 20 | Know whether a team satisfies rules | Given a prepared team, when validating, then the result and documented reasons match the selected rules, and an invalid team cannot start an encounter. | D14–D16 / T12 |
| US-17 / RED / 21 | View encounters and characteristics | Given player eligibility, when listing offers, then their available approved wild encounters and permitted characteristics are displayed. | D17, D19, D20, D29 / T13 |
| US-18 / RED / 22 | Start an encounter with selected team | Given an available offer and valid owned team, when start is accepted, then a durable owner-bound encounter records the selected team/version; invalid starts leave no accepted gameplay result or reward. | D16–D20, D30 / T14 |
| US-19 / RED / 23 | Resolve by rules with success/failure | Given approved calculation fixtures, when resolving, then outcomes match the rules, depend on selected team/monster characteristics, and include reachable success and failure examples. | D06–D08, D19, D21–D25 / T15 |
| US-20 / RED / 24 | Understand result and participating team | Given an owned recorded result, when reading its details, then outcome, participating team snapshot and approved explanation/effect status are visible. | D23–D26, D29, D32 / T16 |
| US-23 / RED / 27 | List previous encounters | Given completed owned encounters, when listing history, then prior results are consistently ordered and retained across restart, without leaking others' results. | D29, D34, D35 / T17 |
| US-24 / RED / 28 | Inspect prior encounter details | Given a previous owned encounter and later team/content changes, when reading details, then the original team/result remains understandable from its saved versions/snapshot. | D05, D23, D29 / T18 |
| US-25 / YELLOW / 29 | Protect collection/history/progress from tampering or loss | Given authorized saved gameplay, when forged writes, duplicate effects, crash/restart or a disposable restore is exercised, then integrity/ownership holds and approved recovery restores/reconciles the state. | D28, D30–D36 / T19 |
| US-28 / RED / 32 | Perform core actions through simple interface | Given the approved core APIs, when a player uses Vue, then registration, preparation, encounter and history journeys work through HTTPS Gateway alone without important frontend gameplay logic. | D01, D18, D29, D33, D34 / T20 |

**Optional scope boundary:** US-04/07/08/13/21/22/26/27 are GREEN. No avatar/name customization, starter selection, affiliation choice, monster improvement, escape, interactive encounter actions, friends or PvP is mandated by this draft. Explicit inclusion requires additional criteria/dependencies and tests, especially D09/D13/D18. Mandatory account protection and invalid input handling remain required regardless of optional scope.

## 18. Automated tests required to verify the gameplay

**OFFICIAL — PDF §5:** component tests for at least three internal microservices (Gateway/DB managers do not count); every endpoint needs valid-input 2xx and invalid-input error cases. Component/integration requests use exported Bruno/Postman-compatible JSON collections. Test game rules, ownership, outcomes and persistent progress. Locust targets Gateway only and exercises core functions. Tests must not treat a proposed formula as an approved oracle.

**PROPOSED future test plan; no gameplay tests executed in this document review:**

- **T01–T20 — story suites:** implement section 17's mapped positive cases plus invalid/unauthenticated/cross-owner cases for the corresponding endpoints. Run Player, Collection and Encounter component collections directly in authorized disposable environments and reuse applicable requests through Gateway in integration. Document exact input, expected response/body/state, rule/content revision and story link. Negative cases must verify no unauthorized mutation, not merely an error code.
- **T21 — pure rules/content tests:** approved golden fixtures for every outcome, ties/boundaries, attributes and lead aggregation, Charters/habitats/traits/Bonds if included, numeric domain/rounding and rank equality at discussed thresholds only after approval. Verify deterministic replay and reachable success/failure. Property tests check invariants (ownership, bounded team, single outcome, no non-finite result, no duplicated effect); do not assert invented monotonicity or balance properties.
- **T22 — service-owned PostgreSQL tests:** catalogue integrity, owner constraints, team versions, starter/effect uniqueness and atomic local mutation/receipt, migrations, persistence across restart, concurrent duplicate keys and changed-payload conflict. Use disposable databases and approved local test credentials.
- **T23 — lifecycle and failure integration:** crash before/after acceptance/result commit/delivery/receipt; network failure; delayed acknowledgements; concurrent starts/team edits; content or eligibility revision; permanent effect rejection. Assert one durable result, stable saved inputs, visible pending state and eventual approved reconciliation without duplicate rewards. No claim of cross-database atomic commit.
- **T24 — security/abuse:** forged identity/outcome/reward/seed, cross-owner IDs/history/team, replayed service commands, unauthorized service identity, invalid JWT signature/issuer/audience/time, malformed payloads and numeric overflow. Test invalid/untrusted certificates fail and trusted TLS succeeds; do not disable verification to obtain a pass. Keep sensitive data encrypted under the approved security design and omit tokens/keys from artifacts.
- **T25 — loss recovery/history:** restore disposable backups according to the approved recovery policy, then check ownership, historical snapshots, operation/effect deduplication and pending reconciliation. Confirm a changed current team/catalogue does not rewrite old result details. Recovery evidence must cover all three service-owned stores; persistence tests alone do not prove recovery from loss.
- **T26 — Gateway user journey/performance:** end-to-end core journey including both successful and failed negotiations, returning player and history; browser requests only Gateway and backend works without Vue. Locust uses Gateway URLs only, with disposable users and approved workload/content. Workload sizes, latency/error targets and rate limits are decisions, not fabricated professor thresholds.

Rule fixtures require the exact approved inputs, intermediate expected values, final outcomes and effects. A fixture rejected by the authoritative rules must fail the suite; changing tests to accommodate an implementation is not acceptance. Store redacted executed evidence and distinguish PASS, FAIL, NOT TESTED and BLOCKED. All future gameplay execution here is **NOT TESTED / BLOCKED** until its dependent decisions and environment are ready.

## Decision register — all UNRESOLVED

Recommendations below are **PROPOSED**, not approvals. For each row the group must record selected alternative, complete values/content where needed, rationale, approvers, date and exact document/rules revision. “No direct effect” does not remove the need for a consumer contract. Collection and Encounter impacts are listed separately so neither team has to infer the other service's behavior.

| ID / question | Available alternatives | Recommended choice and reason | Effects on Collection Service | Effects on Encounter Service |
|---|---|---|---|---|
| D01 — What is the minimal objective and feature scope? | Repeatable collection core loop; campaign completion; expanded competitive/interactive game | Start with the official repeatable core loop; explicitly accept or defer every optional mechanic to keep scope reviewable. No victory target is set. | Implement only approved catalogue/ownership/team and optional Bond scope. | Implement approved finite negotiation/result/history; no assumed campaign/PvP. |
| D02 — What triggers onboarding and when is a player ready? | Player-coordinated grant; Collection lazy grant; separate orchestration at Gateway | Backend Player onboarding coordinates a retryable Collection grant and exposes pending/ready status; one owner coordinates identity without frontend reward orchestration. Exact operation contract remains to approve. | Persist grant completion per player/policy and return durable readiness receipt. | Reject admission until approved readiness evidence is available; outage is not gameplay failure. |
| D03 — Which starter species/count and how are they selected? | Fixed grant; server-random grant; player-selected grant (optional US-07) | Prefer a fixed team-usable starter policy for minimal scope; team must supply exact species/count and approve it against D14. No contents supplied here. | Version the policy; atomically grant once; validate it can form a first team. | Design initial encounters compatible with an approved starting team, without promising all starts succeed. |
| D04 — What is the complete catalogue and licensed media? | Discussed ten species; revised catalogue size; handcrafted or approved generated content | Review a complete species/content/media-rights table before implementation; preserve ten only if approved. Every monster needs image and at least two influential characteristics. | Own content table/validation and image references; do not seed invented values. | Consume approved characteristic/content versions and test actual influence. |
| D05 — Can content change or disappear? | Mutable records; immutable published versions; frozen whole catalogue | Prefer immutable published versions with explicit retirement; prevents retroactive history changes. Migration/compatibility details need approval. | Retain referenced species definitions; define available vs retired content. | Pin accepted content; reject incompatible offers and keep old results interpretable. |
| D06 — What are attribute domains/types and valid values? | Bounded integers; fixed-decimal values; continuous values | Prefer a finite bounded integer content domain for understandable tests; team must set exact bounds and all species values. No bounds invented. | Enforce approved domains in catalogue/owned data. | Reject invalid inputs; use same domain in demands/calculation fixtures. |
| D07 — How are team attributes and lead weighting combined? | Unweighted aggregate; weighted aggregate with lead; lead-only contribution | Preserve the discussed weighted-lead design only with a complete approved aggregation rule/weights and demonstrated influence; otherwise explicitly defer it. | Return approved member attributes/lead identity and versions. | Implement approved aggregation; no guessed averaging/weight coefficient. |
| D08 — What are modifier order, rounding, ties and numeric safety rules? | Exact arithmetic then final rounding; staged rounding; discrete lookup | Prefer explicit exact/fixed arithmetic and one documented conversion point where feasible; approve full order, rounding and overflow behavior with fixtures. | Store valid source values without duplicating resolution math. | Own calculation order and numeric checks; fixtures determine boundaries. |
| D09 — Are Charters included, and how are they selected/changed/effective? | Defer optional affiliation; fixed Charter; player choice among discussed names | Recommend deferring optional Charter choice/effects from the first mandatory baseline because effects and balance are undefined. If the team explicitly includes US-08, approve selection/change policy and exact effects; Player owns state. Retain all three discussed names for that decision. | Consume only approved onboarding/Bond effects if any; no Charter ownership. | Snapshot approved Charter effects; if deferred, no implicit bonus. |
| D10 — What are Standing, Rank and their thresholds/bounds? | Defer named progression; derived Rank from Standing; separately stored synchronized Rank | If adopted, prefer Rank derived from approved Standing rules; approve starting value, changes, caps, names and comparison at discussed 30/120. Player applies state changes. | No direct progression ownership; display supplied Player state only if needed. | Emit approved progression intent; snapshot eligibility inputs and never assign arbitrary rank. |
| D11 — Which habitats/traits and how do effects combine? | Descriptive only; explicit conditional modifier table; broader rule system | Prefer a small explicit table if adopted; approve lists, conditions, stacking/exclusivity/order and values. Descriptive metadata cannot masquerade as influential gameplay. | Own versioned metadata/reference validation. | Evaluate approved effects and record explanatory contributions. |
| D12 — Is ownership species-unlock or individual-instance based? | One unlock per species; distinct owned instances allowing repeated species | Prefer identifiable owned instances for stable Bonds/provenance, with species-distinct teams separately enforced if approved. Approve duplicate ownership behavior first. | Choose keys/model/uniqueness and owner-scoped contracts. | Reference actual selected owned identities and snapshot species; awards obey D27. |
| D13 — Are Bonds included and what changes them? | Defer optional progression; static discussed range; dynamic progression | Recommend deferring optional Bond progression from the first mandatory baseline to avoid unapproved progression/balance rules. If explicitly included under US-13, approve initialization, discussed 1–5 range, triggers/recipients/increments/caps/effects; no implied values. | Own Bond state and authorized idempotent transitions. | Read snapshot and emit only approved earned changes, not arbitrary new values. |
| D14 — What makes a team valid? | Discussed up-to-three distinct species; revised bounded composition; alternate lead requirement | Prefer the discussed bounded distinct-species concept only after approving exact maximum/minimum and lead/member eligibility; exclude empty encounter teams. No new numeric bound set. | Validate ownership, size/distinctness and lead; expose reasons. | Require a valid approved team and retain participating snapshot. |
| D15 — How many saved teams and which edits are allowed? | Single saved preparation team; multiple saved teams; incomplete drafts allowed/rejected | Prefer one selected preparation resource with explicit draft validity; team must approve resource count, edit/replace/remove semantics and deletion behavior. | Own membership/version/edit conflicts and invalid-draft reporting. | Reference approved team/version; never treat a draft as start-valid. |
| D16 — How is the admission race with team/ownership changes closed? | Immutable validated snapshot; reservation/lock; revalidation at resolution | Prefer Collection-issued validated immutable snapshot with version checks when issuing it; approve validity/ownership lifecycle and snapshot admission protocol. Locking is unnecessary unless chosen rules require it. | Atomically validate and issue snapshot/version; reject stale edit expectations. | Accept approved snapshot policy, persist it and do not read a moving team during resolution. |
| D17 — What encounters/tiers exist and who can see/reuse them? | Fixed offers; generated personal offers; shared offers; repeatable/nonrepeatable | Prefer versioned player-scoped offers for clear ownership; approve exact tier/content tables, visibility, eligibility, consumption/expiry and repeatability. No tier numbers/expiry invented. | Provide catalogue/wild references and relevant team data; no offer ownership. | Own availability, admission and content rules; prevent unauthorized offer reuse. |
| D18 — Is negotiation immediate or interactive, and when does it terminate? | Single backend resolution; turn/action sequence (optional US-22); escape (US-21) | Prefer immediate server resolution after accepted start; explicitly approve lifecycle, cancellation before acceptance, technical failure recovery and whether escape/actions are excluded. No round limit invented. | Snapshot input once; avoid hidden ongoing team mutation. | Define finite terminal result and durable pending work; never confuse timeout with Rebuff. |
| D19 — Is generation/resolution random and how are refresh/rerolls handled? | Deterministic templates; seeded server randomness; client-chosen randomness | Prefer deterministic resolution for minimal scope; if variety needs randomness, persist server draws and rules before resolving, with approved distribution/refresh policy. No seed secrecy exposed to player. | Consume no randomness; persist resulting authorized awards. | Own generation/replay; retries cannot reroll and client cannot set seed. |
| D20 — What eligibility, concurrency and repeat-play constraints apply? | Versioned eligibility snapshots; live eligibility locks; unrestricted/restricted parallel starts | Prefer explicit admission-time eligibility snapshot with documented parallel-start policy; approve rank/tier gates, active-operation/resource limits and farming constraints before implementation. | Define whether the same team/monster may support concurrent snapshots. | Enforce approved admission/limits; do not invent cooldowns or rank gates. |
| D21 — How are wild demands/difficulty constructed? | Content lookup; formula from wild attributes/tier; generated ranges | Prefer an explicit versioned demand table for auditability unless approved formulas are supplied; team must populate exact demands and demonstrate reasonable reachable success/failure. | Supply approved catalogue inputs; no difficulty calculation. | Own demand construction and approved tier/wild characteristics; no arbitrary defaults. |
| D22 — Which exact comparisons decide negotiation? | Per-attribute thresholds; scalar score; multi-condition lookup | Prefer an explicit auditable predicate table covering all approved dimensions; approve every operator, threshold, equality and tie case. No comparator/formula chosen implicitly. | Ensure at least two source characteristics demonstrably influence fixtures. | Implement the approved predicates and reject incomplete/inconsistent rule content. |
| D23 — How are rules pinned, replayed and changed? | Resolve with current rules; freeze version per accepted encounter; migrate unfinished operations | Prefer freeze rules/content/inputs per accepted operation and retain replay information; approve compatibility and treatment of unfinished work on deployment. | Preserve referenced versions/snapshots and compatible effect commands. | Persist rules/version/draws and never re-resolve a completed result under new rules. |
| D24 — What are exact predicates/precedence for four named outcomes? | Mutually exclusive truth table; ordered overlapping predicates; fewer labels | Prefer a total explicit truth table using all discussed labels only if the team can supply meaningful disjoint cases; approve Flawless-vs-Accord relation and every fallback. | Map approved outcome effects only through D26 commands. | Own classification; require fixtures for each label, ties and no uncovered result. |
| D25 — Which labels mean success/failure? | Accord/Flawless success, Rebuff failure, Truce neutral; Truce success; other explicit mapping | Prefer explicit success/failure plus optional neutral classification, with Truce decided separately; official requirement needs reachable success and failure, not a particular mapping. | No reward assumption from a success flag alone. | Return approved category alongside outcome; demonstrate both official cases reachable. |
| D26 — What exact captures/rewards/penalties follow each outcome? | Fixed outcome table; tier/condition-based schedule; explicit no-effect cases | Prefer an approved outcome/tier effect table, including every capture/Bond/Standing recipient and exact amount or explicit no effect; team must supply all values. | Apply approved ownership/Bond effects with provenance. | Compute immutable effect intents from rules/result; never accept player reward amounts. |
| D27 — What happens on duplicate capture or full collection? | Permit instances; species deduplication; convert to approved alternate effect; reject/defer; bounded/unbounded ownership | Prefer preserving an earned entitlement for reconciliation rather than silently discarding it; approve duplicate/capacity limits and exact alternative effects, if any. | Enforce approved uniqueness/capacity and durable grant status atomically. | Record actual receipt/pending rejection; do not change outcome or invent compensation. |
| D28 — Who may apply effects and how is provenance verified? | Authenticated Encounter command; owner retrieves trusted result; player-submitted authoritative outcome is REJECTED (violates backend authority) | Prefer narrowly authorized service commands binding owner/result/rules/effect and payload identity; protected writes require service authority, not ordinary player JWT. Security design must approve service identity. | Validate sender/contract and atomically record receipt with mutation. | Deliver only persisted approved effects using scoped service authorization. |
| D29 — What history/explanation is retained and visible? | Result-only; full snapshot/explanation; restricted diagnostic plus player summary | Prefer permanent owner-readable result/team snapshot and understandable explanation, with restricted replay details; approve exact fields, ordering/pagination, visibility and lifecycle retention. | Preserve historical references without rewriting Encounter records. | Own immutable snapshots/history/access control and redacted explanation. |
| D30 — How are request/effect keys scoped, replayed and retained? | Caller key+fingerprint; server operation identity; no durable deduplication | Prefer owner/operation/key/fingerprint for external commands and stable result/effect identity internally; approve replay response, conflicts, key format and retention so old retries cannot duplicate effects. | Durable starter/effect uniqueness and prior-receipt replay. | Durable start uniqueness, single result and idempotent delivery identity. |
| D31 — How are effects durably delivered and retried? | Durable intent/outbox with REST retry; synchronous-only calls; external broker | Prefer durable local intents and REST retries within existing services; approve scheduler/backoff/limits/receipt retention and operator alerts. No new broker/service required. | Retryable authorized endpoint; durable deduplication receipt. | Commit intents with result; resume after restart and handle lost acknowledgements. |
| D32 — How are partial or permanently rejected effects exposed/repaired? | Visible pending reconciliation; report completion early; compensate/rollback | Prefer visible pending effects and controlled retry/reconciliation; approve when completion is declared and any compensation rather than pretending distributed atomicity. | Report applied/rejected receipt and preserve entitlement for approved repair. | Persist per-target status; expose pending/failure and mark reconciled only from durable receipts. |
| D33 — What identity/context may cross service boundaries? | Validated user context plus scoped service identity; approved token relay policy; trusting client-supplied identity is REJECTED | Prefer validated user identity at entry and explicitly scoped service authorization for internal calls; approve claims/audiences/delegation with IHEB/ASAD and lab guidance. No trust in arbitrary headers. | Derive owner/check service authority; reject forged context. | Bind offer/start/history/effects to same player; verify all providers over TLS. |
| D34 — What are contract errors, query bounds and abuse controls? | Explicit validation/conflict/not-found policy; opaque uniform errors; ad hoc responses | Prefer consistent machine-readable error categories without secrets; approve status codes, pagination/payload/rate bounds, catalogue access policy, enumeration policy, compatible contract versions and performance workload/acceptance targets. Values remain unset. | Publish catalogue/team/effect API errors and bounded input/query rules. | Publish admission/history/effect-status errors; reject outcome/seed injection and abusive retries. |
| D35 — How is saved state protected from loss and restored consistently? | Tested coordinated backup/reconciliation; per-store backups with recovery ledger; persistence-only loss protection is REJECTED (insufficient US-25 evidence) | Prefer tested service-owned backups plus restore/reconciliation of result/effect ledgers; approve recovery points/targets, key handling and procedure. Persistence alone does not satisfy loss protection. | Restore owned state and deduplication records consistently; verify integrity. | Restore history/result/outbox/receipts and compare durable receipts with recipient state before reconciliation; do not blindly resend grants after independent restores. Coordinate Player too. |
| D36 — What happens to account or owned content lifecycle changes? | Defer deletion/release; approved archival; deletion with cross-service policy | Prefer no player release/trade/deletion feature in mandatory gameplay scope unless explicitly approved; define revoked account access and retention obligations with security review. | Do not silently delete awarded/selected entries; follow approved ownership lifecycle. | Reject revoked identity starts/reads; preserve/restrict historical data under approved policy rather than accidental cascade. |

## Four-student approval checklist

- [ ] **Scope and authority (D01):** all four agree on mandatory versus optional features, discussed concepts, and exact approved revision; no proposed mechanics are mislabelled official.
- [ ] **Content and team rules:** complete D03–D08/D11–D16, including real species/media tables, attributes, team/lead rules and any Bonds. YOUNES and KUMAR confirm compatible inputs.
- [ ] **Progression and optional features:** complete D09/D10/D13; explicitly include or defer Charters/Bonds and record any GREEN story criteria. IHEB confirms Player ownership.
- [ ] **Encounters and mathematics:** complete D17–D25 with lifecycle/termination, availability, exact calculations, all boundaries and fixtures showing success and failure. KUMAR and YOUNES agree on versions/snapshots.
- [ ] **Rewards and history:** complete D26–D29/D32 with full effects table, duplicate/capacity policy, participating-team history and pending reconciliation semantics.
- [ ] **Integration and integrity:** complete D02/D20/D23/D28/D30–D36 with identity/TLS contracts, retries/concurrency, abuse protection and tested recovery plan. IHEB/ASAD coordinate contracts; no GitHub identities inferred.
- [ ] **Acceptance and evidence:** review every section 17 story and section 18 test plan; unresolved numeric/content fields are filled by team decisions, not implementation defaults.
- [ ] **Approval record:** IHEB, YOUNES, KUMAR and ASAD each record approve/revise, date, exact revision and any scoped exclusions. Separate protected-action approval is required before commit/publication. No boxes are pre-checked.

| Reviewer | Decision | Date | Exact document/rules revision | Remaining exclusions |
|---|---|---|---|---|
| IHEB | UNRESOLVED | — | — | — |
| YOUNES | UNRESOLVED | — | — | — |
| KUMAR | UNRESOLVED | — | — | — |
| ASAD | UNRESOLVED | — | — | — |

## Review evidence and stopping boundary

This review is documentation-only. Before editing, Architect-Supervisor approved the narrow one-file scope and source/decision separation. Positive document expectations: all 18 requested sections, all 20 mandatory stories, every discussed concept preserved with its authority label, open decisions with alternatives/recommendations and Collection/Encounter effects, and a concise team checklist. Negative expectations: no invented numeric mechanics, falsely approved rules, missing participating team/history or loss-recovery coverage, cross-database access, client-authored results or unsupported runtime claims.

**Document verification — 2026-11-08:** Independent QA-Security review **PASS for decision-readiness only**. Executed Python checks verified the 18 ordered sections, 36 unique populated decision rows with all requested fields, the 20 mandatory story IDs/classifications/worksheet rows against the actual Project backlog, eight unchecked checklist groups, valid local links and bounded decision/test references. `git diff --check` passed. QA reviewed the authority distinctions, optional-feature recommendations, local-only atomicity, lost acknowledgements, payload conflicts, concurrent effects and restore reconciliation. This verifies the document, not gameplay or team approval.

Gameplay execution is **NOT TESTED / BLOCKED**. No gameplay test, scan, deployment, commit or publication occurred in this review. Only this specification was changed; existing unrelated work was preserved. Stop after presenting this decision-ready document for team review.
