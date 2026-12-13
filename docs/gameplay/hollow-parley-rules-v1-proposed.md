# Hollow Parley — Gameplay Rules v1.0 Proposal

**APPROVED BY PROJECT COORDINATOR — v1.0 DEVELOPMENT BASELINE**

Coordinator approval recorded 2026-11-10.

- **Approver:** IHEB.
- **Exact approved source revision:** SHA-256 `4d70d8e1170ff9ea387e28a5bbaff52a437f39ff863455e2f641da72f22e6515` (complete rulebook before this approval annotation).
- **Scope:** All gameplay mechanics, numerical formulas, species statistics, traits, Bonds, Charters, encounters, progression, rewards and core cross-service behavior defined in this revision.
- **Authority:** Internal development baseline approved by the project coordinator. YOUNES, KUMAR and ASAD individual review status remains unconfirmed.
- **Change control:** Changes to approved numerical gameplay rules require a documented change proposal. Git publication is separately authorized.

Originally reviewed 2026-11-08. The following is the complete owner-selected gameplay model supplied for review, plus explicitly labelled engineering selections for durable execution. It does not record approval by Younes, Kumar or Asad. Coordinator approval authorizes development; publication remains separately controlled.

## 1. Authority and preservation

**OFFICIAL:** [professor requirements](../requirements/Monster_Tamer_Functional_Requirements.pdf) §§1–6 and RED/YELLOW stories in the `Project backlog` worksheet of `docs/requirements/Monster_Tamers_Backlog.xlsx`. `Realistic backlog` is not authoritative. They require protected registration/login/progress; catalogue/images and at least two encounter-influencing characteristics; initial monsters; bounded owned teams; reachable encounter success/failure; documented lifecycle/contingencies; consistent permanent rewards/results and participating-team history; protection from tampering and loss. The numerical rules and named content below are **group-designed**, not professor-issued.

**OWNER-SELECTED:** the latest thirty-rule request and the owner's complete catalogue/trait/formula clarification. Earlier missing-statistics/source questions are resolved by that clarification. **DELEGATED SELECTION:** independent uniform jitter in §5 is selected under the owner's delegated authority, rather than falsely described as an earlier explicit probability. **ENGINEERING PROPOSAL:** contracts, result sequencing, receipts and retry/recovery design are concrete choices within the established three-service architecture.

The [original 36-decision draft](hollow-parley-specification-draft.md), including all alternatives, remains unchanged: SHA-256 `6d75ee96ca0df54eaaced5f5daf5302d938fa08aa636496b424a6dbc08541500`. §11 maps every D01–D36 entry. This revision replaces the earlier proposed instance ownership, unresolved numerical placeholders, independent reward-recipient inference and gate-until-reconciliation recommendation. No original alternative is erased. Original professor files remain excluded from Git publication pending redistribution permission.

**Pre-edit review:** Architect-Supervisor approved one-file rule consolidation and protocol design; refreshed review requires the gameplay gate to release when the result commits, independent of reward delivery. Positive checks: exact content/formulas/order, four generated outcome fixtures, catalogue reachability, species-unlock consistency and once-only base/bonus settlement. Negative checks: false student approvals, trait/order deviations, runtime-state bonus inferred from old snapshots, reward delays blocking new results, invented cross-service transactions or unsupported execution claims. QA evidence appears in §13.

## 2. Objective, journey and service ownership

Hollow Parley is a negotiation-based monster-collection game. Players authenticate, choose a Charter once, receive fixed starters and save named teams. For each encounter they choose an unlocked tier, obtain a sighting, select a saved team and request one backend resolution. They can then inspect the outcome, pending or applied rewards and immutable history.

| Owner | Authoritative state and responsibilities |
|---|---|
| Player — Iheb | Canonical identity/profile; one-time Charter; Standing/derived Rank; onboarding coordination; Standing settlement ledger |
| Collection — Younes | Species catalogue, one owned entry per player/species, Bonds, up to five named ordered teams, actual capture/Bond decisions and bonus entitlements |
| Encounter — Kumar | Sightings/random draws; admission/gameplay gate; immutable snapshots/calculation/result/history; result sequence and durable settlement intents |
| Gateway/Vue — Asad | Authenticated HTTPS entry, Keycloak integration, presentation of state/pending effects; no authoritative results or rewards |

Each service persists its own state and communicates through authenticated HTTPS REST with certificate validation. No service reads another service's database. Backend services coordinate rewards without a client posting results or bonus amounts. No release, trading, PvP, turn-based battle, player action loop, escape or reroll-purchase mechanic is included in v1.

## 3. Complete catalogue, starters, ownership and progression

### 3.1 Ten predefined species

Force/Cunning/Empathy base statistics are nonnegative integers in **0–10**. Each species requires a distinct original image; image production/reference packaging remains an implementation deliverable, not permission to change statistics. Habitat has no separate multiplier: it is used by Pack. Trait direction and stacking are exactly §4.

| Species | Habitat | Force | Cunning | Empathy | Trait | Rarity |
|---|---|---|---|---|---|---|
| Mossgrum | Marsh | 6 | 2 | 4 | Steadfast | Common |
| Quillwick | Canopy | 2 | 6 | 4 | Mirror | Common |
| Glimmoth | Cavern | 2 | 4 | 7 | Sway(Force) | Common |
| Dunekit | Dunes | 5 | 5 | 3 | Pack | Common |
| Cragmaw | Cliff | 8 | 3 | 2 | Keystone | Uncommon |
| Thrumlark | Cliff | 3 | 7 | 5 | Sway(Empathy) | Uncommon |
| Bogwhisper | Marsh | 2 | 5 | 8 | Pack | Uncommon |
| Veilfang | Canopy | 7 | 6 | 3 | Sway(Cunning) | Rare |
| Hollowstag | Cavern | 6 | 4 | 8 | Keystone | Rare |
| Saltwyrm | Dunes | 9 | 5 | 4 | Steadfast | Rare |

The fixed automatic starter set is **Mossgrum, Quillwick and Glimmoth**, each at **Bond 1**. Collection grants them once per player and records a durable receipt. Onboarding replay, a new HTTP key, policy redeployment or a later collection view cannot grant them again or increase their Bonds. Player completes onboarding only after identity, Charter and the starter receipt exist.

### 3.2 Species-unlock collection

Ownership is unique **(playerId, speciesId)**. There are no multiple monster instances, release or trading; at most the ten catalogue species can be owned. Newly captured species start at Bond 1. An owned species captured again at Bond 1–4 increases by exactly **1**, capped at 5. A capture when its actual pre-capture Bond is already 5 leaves Bond 5 and grants an additional **5 Standing** through §7. A duplicate taking Bond 4→5 grants **no** extra 5. No other Bond-growth rule is included.

Collection decides against actual serialized capture state, not Encounter's older snapshot. One immutable receipt binds before/after Bond and entitlement to that result; retries never recompute them.

### 3.3 Charters, Standing and Rank

One immutable Charter is selected during onboarding:

| Charter | Bonus to total team power, once |
|---|---|
| Drover | +1 Force |
| Wayfinder | +1 Cunning |
| Mediator | +1 Empathy |

Exact selection replay returns the existing choice; a different later choice conflicts. Standing starts at **0** once, is nondecreasing and has no gameplay cap. Use checked arithmetic/sufficient storage so overflow cannot wrap or silently cap it. Rank is derived atomically:

| Standing | Rank code / name |
|---|---|
| 0–29 | 1 / `RANK_1` / Initiate |
| 30–119 | 2 / `RANK_2` / Envoy |
| 120 and above | 3 / `RANK_3` / Warden |

Rank uses committed Player Standing; pending rewards do not predict an unlock. Optional GREEN affiliation choice US-08 and improvement US-13 are selected group scope and need their criteria/tests; they are not professor-prescribed numerical features.

## 4. Saved teams, traits and exact calculation order

The [named-team change](../collection-service/named-team-review.md) was confirmed on 2026-12-13. Players may save up to five named, ordered teams. Names are unique per player ignoring case. Each encounter selects a `teamId` explicitly. There is no active-team setting. A team contains one to three distinct owned monsters. The same owned monster may appear in several teams, but only once in each team. The first member is Lead. Collection validates size, distinctness and ownership on writes. Admission checks the selected version and current membership before freezing a snapshot. Team edits affect future snapshots only.

For each axis, a Lead contributes `floor(1.5 × baseAttribute)`; a non-Lead contributes its normal base attribute. Each member then adds `floor((Bond - 1) / 2)` to **each** axis. Bond bonus is never multiplied by Lead weighting. Bonds 1/2 give 0, 3/4 give 1, 5 gives 2.

### 4.1 Explicit traits

| Trait | Exact behavior |
|---|---|
| Steadfast | **Team only.** Presence of any Steadfast member forgives at most one failed raw axis with a positive deficit `Demand - TeamPower` of 1 or 2. Choose smallest deficit; ties use Force → Cunning → Empathy. Mark only that effective comparison met. TeamPower does not change. Multiple Steadfast members do not stack. It cannot manufacture raw success or a Flawless margin. |
| Mirror | **Wild only.** After difficulty and jitter, add 2 to the highest base-demand axis. Ties use Force → Cunning → Empathy. No team effect. |
| Sway(axis) | **Wild only.** After difficulty and jitter, set the named final demand to `max(0, baseDemand - 3)`. Other demands unchanged. No team effect. |
| Pack | **Team only.** For each Pack member separately, add +1 to each of that member's contribution axes for every **other** teammate sharing its habitat, capped at +2 per axis per Pack member. No wild effect. |
| Keystone | **Team only, only if Lead.** Add +1 to each axis of that Lead's contribution. No non-Lead or wild effect. |

There is no unspecified stacking, wild Bond, habitat modifier or additional trait effect. Every catalogue species has the single listed trait. With this catalogue, each habitat has only two species, so a distinct-species team can give an actual Pack member at most +1 per axis; the general +2 cap is retained and can be unit-tested without inventing an eleventh species.

### 4.2 Exact ordered algorithm

1. Freeze Player, ordered team/owned Bonds, species/content and wild/sighting snapshots under one rules version.
2. Read each team member's three integer base attributes.
3. Floor the Lead's 1.5× **base** attributes.
4. Use ordinary base attributes for non-Leads.
5. Add each member's Bond bonus to each of its axes.
6. Apply Pack separately to each Pack member's contribution.
7. Apply Keystone only when that member is Lead.
8. Sum all member contributions per axis.
9. Apply the player's Charter +1 once to the associated total axis. This yields **TeamPower**.
10. Calculate wild base demands from wild **base** attributes, chosen tier difficulty and stored jitter using §5.
11. Apply wild Mirror or Sway, if present; these yield final **Demand**. Other wild traits have no effect.
12. Compare TeamPower >= final Demand on each axis.
13. Store all three **rawMet** booleans and positive deficits from those unchanged values.
14. Apply team Steadfast, if eligible, to obtain **met** effective booleans.
15. Classify ordinary outcome by effective met count.
16. Upgrade the all-met Accord branch to Flawless **only** when all rawMet are true and the all-axis margin in §6 holds.
17. Persist exact snapshots, draws, intermediate contributions/demands, raw/effective comparisons, outcome and durable settlement intent.

All arithmetic is integer except the explicitly represented rational tier/Lead multipliers; implement floors exactly, without binary-float rounding. The order is part of the rules, not an implementation optimization.

## 5. Tiers, rarity, persisted generation and availability

### 5.1 Eligibility and draws

| Tier | Difficulty percentage | Minimum Rank | Common / Uncommon / Rare weights |
|---|---|---|---|
| 1 | 80 | 1 | 70% / 30% / 0% |
| 2 | 100 | 2 | 30% / 50% / 20% |
| 3 | 130 | 3 | 0% / 30% / 70% |

Lower tiers remain unlocked after promotion. The player chooses an unlocked tier. Encounter first draws rarity by the selected weights, then draws uniformly among species in that rarity: four Common, three Uncommon, three Rare. Zero-weight rarity is impossible in that tier.

Each axis has an independent server jitter in **{0,1,2}**. **Delegated selection:** each value is uniformly likely; the owner supplied support and independence, and delegated selection resolves the previously unstated probabilities. Server sampling must be unbiased. All rarity/species/jitter draws and content/rules versions are persisted before resolution; repeated requests never redraw an existing sighting.

For each wild axis:

`baseDemand = floor(3 × wildBaseAttribute × tierPercentage / 100) + jitter`.

Jitter is added **after** the floor. Apply only wild Mirror/Sway afterward to produce final demands. Never scale jitter by difficulty or use team/Bond-adjusted wild attributes. Retain base demands, trait changes and final demands for audit/replay. Three independent zero jitters have probability 1/27; supplied zero-jitter fixtures are therefore genuine possible draws.

### 5.2 Sightings and gameplay gate

At most **one OPEN unconsumed sighting** exists per player. Asking again returns that sighting; a changed tier is not a reroll. An admitted encounter consumes it once. There is no cooldown or reroll purchase.

At most **one admitted encounter awaiting a durable gameplay result** exists per player. Admission atomically reserves/consumes the sighting and takes the gate. Rejected admission releases reservation and creates no result or result-sequence gap. On result commit, Encounter releases the gameplay gate **even when rewards are pending**. The player may request another sighting/encounter immediately after the result is durable. Reward settlement is ordered separately (§7), not a second gameplay lock.

New admission snapshots actual currently committed Collection/Player state. Pending captures/Bonds/Standing are shown as pending; they are not predicted into ownership, team power or tier eligibility. Collection and Player may temporarily have different applied reward sequence positions; snapshots record both positions/versions rather than claiming a global atomic snapshot. Team changes affect future snapshots only. A timeout/dependency outage is not Rebuff; pending or repair-needed technical state remains explicit.

## 6. Outcomes, captures, Standing and immutable history

Let `m` be the effective met count after Steadfast:

| Predicate | Outcome / classification | Base Standing | Capture wild species |
|---|---|---|---|
| All raw comparisons met and `2 × TeamPower >= 3 × Demand` on **every** axis | Flawless Accord / success, within all-met Accord branch | `15 × Tier` | Yes |
| `m = 3`, not Flawless | Accord / success | `10 × Tier` | Yes |
| `m = 2` | Truce / neutral | `3 × Tier` | No |
| `m = 0` or `m = 1` | Rebuff / failure | 0 | No |

Equality passes both ordinary comparisons and the Flawless margin. A Steadfast-forgiven result can become Accord but cannot become Flawless when a raw axis failed. Wild traits affect final demands before either comparison. No success/reward probabilities, penalties or extra effects are added.

| Outcome | Tier 1 / Tier 2 / Tier 3 base Standing |
|---|---|
| Flawless Accord | 15 / 30 / 45 |
| Accord | 10 / 20 / 30 |
| Truce | 3 / 6 / 9 |
| Rebuff | 0 / 0 / 0 |

The separate actual-maximum-Bond duplicate bonus is **+5**, not 5×Tier. Collection attests it and Player applies base+bonus together once. Truce/Rebuff cannot get a duplicate-capture bonus because they do not capture.

One backend-controlled resolution commits one immutable result. Recovery may repeat **uncommitted** computation from identical frozen inputs, not reroll a result. Historical records permanently retain ordered participating species/Bonds, Charter/Standing/Rank, sighting/wild/draws/jitter, rule/content version, full calculation trace, raw/effective comparisons, outcome and result time/sequence. Collection/Player receipts are separately immutable. A settlement projection can advance pending→reconciled without editing the gameplay result. No client result or reward-submission authority exists.

## 7. Trusted Collection decision and once-only Standing protocol

### 7.1 Why the previous EffectCommand assumption is superseded

Encounter knows the outcome/Tier but not the captured species' actual Bond when Collection applies pending captures. A stale snapshot cannot decide the maximum-Bond bonus. Collection must atomically decide capture/Bond state and issue an immutable entitlement. Player must verify that actual receipt before applying **both base and bonus once**. No separate bonus-grant route is permitted.

**Engineering selection:** use a monotone per-player `resultSeq` assigned **only** in Encounter's local result+intent commit. Admissions do not consume sequence numbers. Every result, including Truce/Rebuff, advances the sequence and goes through Collection and Player, producing explicit zero decisions where applicable. This gives contiguous settlement order while allowing new gameplay after result commit.

### 7.2 Local transaction sequence

1. **E1 — result commit:** atomically persist the immutable result, next player resultSeq and durable Collection-delivery intent, then release the gameplay gate. Different future encounters may now run while these effects are pending.
2. **C1 — actual capture decision:** verify the scoped Encounter identity/result context and check semantic receipt uniqueness `(playerId, encounterId)` before mutable state. Require `resultSeq = lastAppliedResultSeq + 1`; a future sequence returns retryable `409 SEQUENCE_GAP`. Serialize ownership `(playerId,speciesId)`, including absent-row insertion. Apply new Bond1 entry, duplicate +1 cap5, already-at-Bond5 duplicate unchanged5/bonus5, or no-capture/bonus0. Commit mutation, applied sequence, immutable CollectionReceipt, **explicit** zero-or-five entitlement and durable receipt/outbox record in one Collection transaction.
3. **Receipt delivery:** Encounter retries the same immutable capture command from its durable intent, or GETs the stored receipt after an acknowledgement timeout. Collection's local outbox records receipt availability for repair/audit; the selected normal path is Encounter retry/fetch, not a synchronous callback chain. A crash after C1 leaves the same receipt/entitlement available.
4. **E2 — Player intent:** persist Collection receipt ID/digest in a durable Standing-delivery intent. Encounter sends no Standing amount; its request identifies the immutable result and receipt.
5. **Player verification:** first check an existing semantic application receipt for exact replay. Otherwise fetch CollectionReceipt by encounter ID from the **configured Collection service origin**, never a caller-supplied URL. Verify receipt ID/digest, player, encounter, resultSeq, result/rules/policy digest, outcome, Tier and species match. Service-authenticated HTTPS protects provenance; a copied user body is not evidence. Missing receipt is retryable, not a zero bonus.
6. **P1 — atomic total settlement:** require Player's next contiguous resultSeq; future sequence is retryable 409 SEQUENCE_GAP. Compute base from §6, bonus5 only for Collection's verified pre/post Bond5 `MAX_BOND_DUPLICATE`, else0 for an explicit valid zero entitlement. Atomically apply base+bonus, derive Rank, advance applied sequence and commit immutable StandingReceipt. A zero result still commits a receipt/sequence. Never accept client-proposed Standing or Rank.
7. **E3 — reconciliation:** persist the matching Player receipt and mark this result's effects RECONCILED only once both receipts are durable. This does **not** control the already-released gameplay gate. Delivery errors remain visible as PENDING/REQUIRES_REVIEW, not a changed negotiation outcome.

Both recipients reject a changed result binding under the same semantic player/encounter identity. Different transport keys/UUIDs cannot create another business effect. For old exact commands, replay the original immutable receipt **before** current-sequence/state checks. An old sequence without a corresponding receipt, or conflicting sequence ownership, requires review rather than blind application. Each local mutation and deduplication receipt is one transaction; no cross-database transaction, exactly-once network delivery or global snapshot is claimed.

### 7.3 Immutable receipt semantics

`CollectionReceipt` = `{receiptId,playerId,encounterId,resultSeq,resultDigest,rulesVersion,policyDigest,outcome,tier,speciesId,decision,bondBefore,bondAfter,bonusEntitlement,collectionVersion,committedAt}`.

- `decision`: NEW_SPECIES (before=null, after=1), DUPLICATE_BOND_INCREASE (before1–4, after=before+1), MAX_BOND_DUPLICATE (before=after=5), or NO_CAPTURE (before/after=null, no mutation).
- `bonusEntitlement` = `{entitlementId,kind,standingAmount}`. `kind` is exactly `MAX_BOND_DUPLICATE` (amount5) or `NONE` (amount0). Every receipt has an explicit entitlement, including no-capture. IDs and semantic keys bind it to one player/result/sequence; replay never turns an earlier zero into five.
- Collection issues the entitlement in the **same** transaction as the actual decision. Player validates the receipt, amount/kind and pre-state; ordinary player credentials cannot issue/read internal grant authority.

`StandingReceipt` = `{receiptId,playerId,encounterId,resultSeq,resultDigest,collectionReceiptId,collectionReceiptDigest,entitlementId,baseStanding,bonusStanding,totalStanding,standingBefore,standingAfter,rankAfter,progressionVersion,committedAt}`. `totalStanding = baseStanding + bonusStanding` is the applied delta, not lifetime Standing. Player's immutable semantic ledger prevents applying it twice even if an entitlement or transport ID is replayed differently.

### 7.4 Failure, ordering and restore tests

| Case | Required invariant |
|---|---|
| Crash before C1/P1 commit | No partial state, sequence advancement or receipt |
| Crash/ACK loss after C1 | Retry/GET returns identical actual pre-state and entitlement; no second Bond increase |
| Crash/ACK loss after P1 | Replay returns identical StandingReceipt; neither base nor bonus repeated |
| Duplicate command with new transport ID | Same semantic receipt; changed payload/result/sequence conflicts409 |
| Result N+1 arrives before N | Retryable SEQUENCE_GAP; no state mutation until predecessor applied |
| No-capture result | Explicit Collection bonus0 and Player base3×Tier/0 receipt advance sequence; no gap |
| Player cannot verify Collection receipt | No base or bonus application; queue retries; new gameplay is still allowed after prior result commit |
| Pre-Bond4 then two successful captures N/N+1 | C applies4→5/bonus0, then5→5/bonus5 in result order, irrespective of stale snapshots or network arrival order |
| Base result pending but next gameplay requested | Admit from committed state when gameplay gate is free; pending ownership/Standing is not predicted |
| Independent restore | Compare state and semantic ledgers with durable results/intents; quarantine inconsistent applied sequences/receipts before repair, not normal blind reward retry |

Backups must include game state, receipts, sequence cursors, deduplication/outbox/intents and retained rules/keys. An old Encounter acknowledgement is not proof a restored recipient still has a mutation. A tested reconciliation procedure repairs service-owned stores without double grants; no destructive live-data recovery is authorized by this document.

## 8. Updated authenticated HTTPS REST contracts

All routes below except the existing Player profile endpoint are **unimplemented proposed contracts**. Current `POST /api/v1/players/me` retains no body, `201 {playerId,displayName}` for provisioning **or retrieval**, and Location `/api/v1/players/me` per [existing OpenAPI](../api/player-service.openapi.yaml). New OpenAPI specifications follow after approval; this document does not implement APIs.

### 8.1 Common wire, identity and replay contract

Canonical player UUID comes from Player's issuer/subject mapping. Public bodies cannot substitute an owner. Internal routes require narrowly scoped recipient-audience service JWTs and protected actor/result binding; ordinary user JWTs and unsigned player headers cannot authorize effects. All TLS certificates are verified. No token/key/secret belongs in persisted public history or artifacts.

IDs are opaque UUIDs; versions/digests nonempty strings; times UTC RFC3339. Base attributes are integers0–10; calculated powers/demands/Bond bonuses/rewards/Standing are mathematically nonnegative integers with checked exact arithmetic. Standing and every Standing amount/delta, plus resultSeq/appliedResultSeq cursors, use canonical decimal **strings** on the JSON wire (`0` or a nonzero digit followed by digits), parsed with arbitrary-precision/checked integer arithmetic; Vue must not round them through JavaScript Number. Examples in mathematical tables are numbers, not JSON payloads. Tier/Rank are integer1–3, Bond integer1–5. Unknown/malformed mutation fields are rejected. Rarity and trait enums match §3/§4; empty team draft is explicit invalid preparation.

Errors are `{code,message,retryable,correlationId}`: 400 INVALID_REQUEST; 401 missing/invalid authentication; 403 wrong service/operation authority; uniform public404 RESOURCE_NOT_FOUND; 409 KEY_CONFLICT/VERSION_CONFLICT/CHARTER_ALREADY_SELECTED/GAMEPLAY_IN_PROGRESS/SIGHTING_UNAVAILABLE/RULESET_MISMATCH. SEQUENCE_GAP is409 with retryable=true; it is not a gameplay rejection. Approved-rule errors are422 TEAM_INVALID/NOT_READY; missing configuration/dependency is503 RULESET_UNAVAILABLE/DEPENDENCY_UNAVAILABLE. A technical error never becomes Rebuff.

The [saved-team API](../openapi/collection-service.yaml) returns `{items}` in creation order. Team creation takes `name` and ordered `monsterIds` without an idempotency key. Team edits take either or both fields and return an updated numeric `teamVersion`. Send that version as decimal text in `expectedTeamVersion` at encounter admission.

Other POST mutations require `Idempotency-Key`. Immutable settlement PUTs use player/encounter identity and Charter PUT uses one-time semantic identity. Resource create201/exact replay200 returns the same immutable receipt; asynchronous start/onboarding create/replay202 returns the original acknowledgement. Replay lookup precedes mutable validation. Business-effect receipts continue deduplicating after HTTP-key expiry. Paginated list calls require positive `limit`, optional opaque `cursor`, and return `{items,nextCursor}`; history orders descending recordedAt/encounterId, catalogue/collection ascending speciesId. Numeric query/rate/retention limits are engineering configuration, not new game mechanics.

### 8.2 Species-unlock shapes

`Species` = `{speciesId,speciesVersion,name,imageUrl,baseAttributes,habitat,trait,rarity}`. `CollectionEntry` = `{speciesId,speciesVersion,bond,entryVersion}`. Collection stores one ownership entry per player and species. The saved `Team` includes `teamId`, `name`, ordered `monsterIds`, `teamVersion`, `valid`, `validationCodes`, and `rulesVersion`.

`TeamSnapshot` = `{encounterId,teamId,playerId,teamVersion,rulesVersion,members}` with ordered members `{position,monsterId,speciesId,speciesVersion,baseAttributes,bond,habitat,trait,rarity,entryVersion}`. Collection returns this snapshot from committed state. Encounter stores the accepted copy. The proposed settlement protocol adds a snapshot identifier, content version, and Collection's applied result sequence. `PlayerSnapshot` = `{snapshotId,encounterId,playerId,tier,charter,charterVersion,standing,rank,progressionVersion,playerAppliedResultSeq,rulesVersion}`. Applied sequence positions need not match while prior effects are pending.

`Result` = `{playerId,encounterId,resultSeq,rulesVersion,contentVersion,policyDigest,resultDigest,sightingSnapshot,teamSnapshot,playerSnapshot,calculationTrace,rawMet,met,outcome,recordedAt,effectsStatus}`. The trace stores every §4.2 stage, wild draws/jitter, base/final demand and Steadfast choice. Outcome is ACCORD/FLAWLESS_ACCORD/TRUCE/REBUFF; effectsStatus is PENDING/RECONCILED/REQUIRES_REVIEW. Immutable result fields do not change when the receipt-derived status projection advances. `resultDigest` covers the canonical immutable fact fields including policyDigest, snapshots, trace and outcome; it excludes its own digest field, mutable effectsStatus and later receipt projections. The canonicalization/hash implementation is an engineering choice, never a change to the bound facts.

### 8.3 Proposed operation catalogue

| Owner / caller | Method / path | Request and success |
|---|---|---|
| Player / authenticated player via Gateway | `GET /api/v1/players/me/state` | 200 `{playerId,charter,standing,rank,progressionVersion,appliedResultSeq,onboardingStatus,rulesVersion}`; no reset/grant |
| Player / authenticated player | `PUT /api/v1/players/me/charter` | `{charter}`; first201, same selection200, different later choice409; immutable Charter/version |
| Player / authenticated player | `POST /api/v1/players/me/onboarding` | `{rulesVersion}` + key; 202 `{onboardingId,status}` PENDING/READY, stable per player |
| Collection / Player service | `PUT /internal/v1/players/{playerId}/starter-grant` | `{grantId,rulesVersion,starterPolicyDigest}`; 201 starter receipt, replay200; exactly three configured starters at Bond1 once per player |
| Collection / authenticated player | `GET /api/v1/species`, `GET /api/v1/species/{speciesId}` | 200 list/Species; ten configured definitions and distinct image references |
| Collection / authenticated player | `GET /api/v1/collection/me` | 200 list of CollectionEntry; one entry/species |
| Collection / authenticated player | `POST /api/v1/teams` | `{name,monsterIds}`; 201 named team;409 duplicate name or max five saved teams |
| Collection / authenticated player | `GET /api/v1/teams`, `GET /api/v1/teams/{teamId}` | 200 caller-owned team list/detail |
| Collection / authenticated player | `PUT /api/v1/teams/{teamId}` | Change the name, ordered `monsterIds` or both. Returns 200 with the updated team or 409 for a duplicate name. |
| Collection / authenticated player | `DELETE /api/v1/teams/{teamId}` | 204 deleted caller-owned team |
| Collection / Encounter service | `POST /internal/v1/team-snapshots` | `{encounterId,playerId,teamId,expectedTeamVersion,rulesVersion}`;201 snapshot;409 stale/invalid team or current ownership mismatch |
| Player / Encounter service | `POST /internal/v1/player-snapshots` | `{encounterId,playerId,tier,rulesVersion}` + key;201 snapshot/replay200; require completed onboarding/Charter and chosen-tier eligibility against committed state |
| Encounter / authenticated player | `GET /api/v1/sightings/me` | 200 `{sightingId,sightingVersion,speciesId,tier,rulesVersion}` or404 none; never generate on GET |
| Encounter / authenticated player | `POST /api/v1/sightings/me` | `{tier,rulesVersion}` + key;201 persisted sighting or200 existing open; no reroll; tier must be unlocked by committed Rank |
| Encounter / authenticated player | `POST /api/v1/encounters` | `{sightingId,expectedSightingVersion,teamId,expectedTeamVersion,rulesVersion}` + key;202 `{operationId,status,encounterId,rejectionCode}`, Location operation route; no stats/results/reward inputs |
| Encounter / authenticated player | `GET /api/v1/encounter-operations/{operationId}` | 200 operation; ADMISSION_PENDING/ADMISSION_REJECTED/RESOLVING/RESULT_RECORDED/RECONCILED/REQUIRES_REVIEW; gameplay gate releases at RESULT_RECORDED |
| Encounter / authenticated player | `GET /api/v1/encounters`, `GET /api/v1/encounters/{encounterId}` | 200 history list/detail with immutable result/snapshots and settlement status |
| Collection / Encounter service | `PUT /internal/v1/encounter-captures/{encounterId}` | CaptureCommand below;201 CollectionReceipt/replay200; bound resultSeq enforces ordered actual capture decisions |
| Collection / Encounter or Player service | `GET /internal/v1/encounter-captures/{encounterId}` | 200 immutable CollectionReceipt or404; service-only, configured service origin |
| Player / Encounter service | `PUT /internal/v1/encounter-standing/{encounterId}` | StandingCommand below; verify actual Collection receipt;201 StandingReceipt/replay200; resultSeq ordered |
| Player / Encounter service | `GET /internal/v1/encounter-standing/{encounterId}` | 200 immutable StandingReceipt or404; trusted reconciliation only |

`CaptureCommand` = `{playerId,encounterId,resultSeq,resultDigest,rulesVersion,policyDigest,outcome,tier,speciesId}`. Path/body encounterId agree. C validates the trusted result context; callers cannot submit Bond targets, bonuses or arbitrary ownership. NO_CAPTURE still creates a zero-entitlement receipt and advances the sequence.

`StandingCommand` = `{playerId,encounterId,resultSeq,resultDigest,rulesVersion,policyDigest,outcome,tier,speciesId,collectionReceiptId,collectionReceiptDigest}`. Player fetches/verifies the Collection receipt and computes the rules, never caller-proposed amounts/Rank. No arbitrary receipt URL is accepted. The former generic independently calculated EffectCommand is superseded by these specific protocols.

## 9. Mathematical validation and golden gameplay fixtures

### 9.1 Full owner-supplied reachable outcome fixtures

All below use actual catalogue species, Bond1, selected Drover, and persisted jitter `(0,0,0)`. The first listed member is Lead. Full trace vectors are `(Force,Cunning,Empathy)`.

| Fixture / admission prerequisite | Team contributions and TeamPower | Wild / tier / final Demand | Raw → effective / outcome / base Standing |
|---|---|---|---|
| F01 — Rank1+, starter team | Mossgrum Lead `(9,3,6)` + Quillwick `(2,6,4)` + Glimmoth `(2,4,7)` + Drover `(1,0,0)` = **(14,13,17)** | Dunekit / Tier1: floor `(12,12,7)`, wild Pack no effect | 3→3; margin fails F/C; **Accord**, 10; captures Dunekit |
| F02 — Rank1+, same starter team | **(14,13,17)** | Cragmaw / Tier1: **(19,7,4)**, wild Keystone no effect | 2→2; Force deficit5 cannot be forgiven; **Truce**,3; no capture |
| F03 — Rank3, same species still Bond1 | **(14,13,17)** | Saltwyrm / Tier3: **(35,19,15)**, wild Steadfast no effect | 1→1; deficits21/6 exceed2; **Rebuff**,0; no capture |
| F04 — Rank2+ with owned Saltwyrm/Hollowstag/Bogwhisper; Tier1 unlocked | Saltwyrm Lead `(13,7,6)` + Hollowstag `(6,4,8)` + Bogwhisper `(2,5,8)` + Drover `(1,0,0)` = **(22,16,22)** | Mossgrum / Tier1: **(14,4,9)** | 3→3; doubled power `(44,32,44)` >= tripled demand `(42,12,27)`; **Flawless Accord**,15; captures Mossgrum |

A concrete positive-probability progression witness is: capture Mossgrum four times and Glimmoth four times with the starter team at Tier1/jitter000, then Quillwick four times. All twelve results are Accord, yielding Standing120 and all three starter Bonds5. Capture Cragmaw five times at Tier1 to reach Bond5/Standing170. Cragmaw5 Lead + Mossgrum5 + Quillwick5 has power(28,19,18) and captures Saltwyrm at Tier2/demand(27,15,12), reaching190. Glimmoth5 Lead + Mossgrum5 + Quillwick5 has power(18,20,24) and captures Hollowstag at Tier2/demand(18,12,24), reaching210. Capture Bogwhisper at Tier1 with the trained starters, reaching220. Saltwyrm/Hollowstag/Bogwhisper are now all Bond1, so F04 is genuinely attainable. In that path Mossgrum is alreadyBond5: F04 has base15 **plus5 duplicate bonus**, total20, reaching240. In any other F04 pre-state, base15 is fixed and Collection decides the conditional bonus from actual Bond. Mossgrum is a starter and never an unowned new capture.

F03 is reachable without changing starter Bonds: the unchanged starter team can capture Dunekit at Tier1/jitter000 ten times. The first five captures create Bond1 and raise it through5, granting5×10=50 Standing; the next five already-at-Bond5 duplicates grant5×15=75, total125/Rank3. Then select Tier3 Saltwyrm for F03. Lower tiers remain available throughout. These are existence witnesses of positive-probability draws, not guarantees of a bounded random wait. Starter-only Bond1 permutations need not yield every outcome. All zero-jitter draws above have positive probability under their tier weights.

### 9.2 Trait/order, arithmetic and protocol golden tests

| Fixture | Expected result |
|---|---|
| T01 — Bond1/2/3/4/5 | Attribute bonus0/0/1/1/2; bonus added after Lead floor and never scaled |
| T02 — Lead bases3/4/5 | `floor(1.5×base)` =4/6/7 |
| T03 — Standing0/29/30/119/120/121 | Rank1/1/2/2/3/3 |
| T04 — starter Drover vs Mossgrum Tier1, jitter(1,0,0) | Power(14,13,17), Demand(15,4,9); raw Force fails by1; Steadfast yields Accord, **never Flawless** |
| T05 — Mossgrum Lead + Bogwhisper, Bond1, Drover | Pack gives Bogwhisper+1 each axis for Marsh teammate; Power **(13,9,15)** |
| T06 — Cragmaw Lead alone, Bond1, Drover | Floor base(12,4,3), Keystone+1 each, Drover+1F → **(14,5,4)** |
| T07 — wild Quillwick Tier1 jitter000 | Base demand(4,14,9), Mirror raises Cunning2 → **(4,16,9)** |
| T08 — wild Glimmoth Tier1 jitter000 | Base demand(4,9,16), SwayForce subtracts3 → **(1,9,16)** |
| T09 — synthetic trait boundary helpers, not new species | Mirror equal-high axes picks F before C before E; Steadfast equal-small eligible deficits same tie order, forgives at most one; Pack per-member cap2; Sway clamps below-zero demand to0 |
| T10 — Flawless exact boundary helpers | Raw power(12,12,12), demand(8,8,8): equality24=24 passes; power(12,12,11) keeps all raw met but last22<24 makes ordinary Accord; these isolate predicate boundaries, not invented catalogue content |
| T11 — already-at-Bond5 successful duplicate | Tier2 Flawless, Collection beforeBond5→5: base30+bonus5=**35** once; exact retry changes neither Bond nor Standing |
| T12 — noncapture at cap | Tier3 Truce/Rebuff with species alreadyBond5: base9/0, bonus0, no Bond change |
| T13 — pending ordered captures | Start committed Standing30, speciesBond4. Two Tier1 Accord results N/N+1 may both snapshotBond4. Deliver N+1 first→SEQUENCE_GAP. C applies N4→5/bonus0, N+1 5→5/bonus5. P applies10 then15, final Standing**55**, never50 or60. Replays do not change55. Both gameplay results may commit before either settlement. |

Raw comparison masks cover all eight Boolean combinations: zero/one true → Rebuff; exactly two → Truce unless Steadfast forgives the remaining eligible deficit, then Accord; all true → Accord/Flawless by the margin. Tests must keep raw and effective masks separate rather than asserting every raw-two case is Truce.

### 9.3 Catalogue encounterability and consistency results

There are four Common, three Uncommon and three Rare species. Per-species chance within a tier is rarity weight divided by that count:

| Rarity / species | Tier1 | Tier2 | Tier3 |
|---|---|---|---|
| Common: Mossgrum, Quillwick, Glimmoth, Dunekit | 7/40 each | 3/40 each | 0 |
| Uncommon: Cragmaw, Thrumlark, Bogwhisper | 1/10 each | 1/6 each | 1/10 each |
| Rare: Veilfang, Hollowstag, Saltwyrm | 0 | 1/15 each | 7/30 each |

All ten species are encounterable at Rank2 via Tier2, and remain encounterable at Rank3 because Tier2 stays unlocked. Rank1 can reach Rank2 through positive Standing on permitted encounters; lower tiers never disappear. This is stronger than assuming Tier3 alone must include every rarity. The fixed three distinct starters make a valid first team, and F01 proves an immediately possible successful starter negotiation.

Trait rules and exact order, starter composition, unique ownership, all four outcome fixtures and reward arithmetic are specified for document-level validation. Actual runtime/component execution and statistical sampler tests remain NOT TESTED until implementation. Once-only bonus is a protocol invariant with fault tests, not an unsupported claim that code already enforces it.

### 9.4 Required automated verification before milestone acceptance

- Pure-rule tests F01–F04/T01–T13, every trait direction/tie/nonstacking/order, floors, all raw/effective outcomes and margin boundaries; golden traces include persisted draws, intermediate contributions, final demands and effects.
- Catalogue/generation enumeration: all ten definitions/images, rarity counts/weights, positive per-species unlocked paths, independent unbiased jitter/species selection and deterministic replay. Verify at least two characteristics affect actual reachable outcomes.
- Collection PostgreSQL tests: unique player/species, starters once, one-team edits, cap transitions, result-sequence ordering and capture+receipt+entitlement+outbox atomicity; different transport IDs cannot duplicate effects.
- Player tests: immutable Charter, Rank boundaries, actual Collection receipt verification, ordered base+bonus+receipt atomicity and immutable replay; ordinary player JWT cannot grant rewards; forged/changed player/Tier/species/digest/receipt/sequence rejected.
- Integration: crash before/after E1/C1/P1/E2/E3, lost ACKs, sequence gaps, zero-reward receipts, pending new gameplay, committed-state snapshots, stale Bond capture classification, independent restores and no blind replay. Verify gameplay can continue after RESULT_RECORDED while reward workers are unavailable.
- Exported Bruno/Postman-compatible component collections for Player, Collection and Encounter: every endpoint valid-input2xx and invalid-input error/no unauthorized mutation. Gateway integration covers core journey/TLS/JWT/ownership; Locust uses Gateway only. Use disposable state, controlled credentials and redacted version-linked evidence.

## 10. Mandatory professor-story coverage and proposed acceptance

The actual `Project backlog` supplies intent, not these student-derived criteria/dependencies. G01 identity/onboarding; G02 catalogue/ownership; G03 team/Lead; G04 calculation/outcomes; G05 progression/rewards; G06 history/retry/recovery; G07 API/Gateway/UI. §9.4 defines positive/negative execution; no implemented/verified story is claimed.

| Official story / classification | Observable acceptance coverage / tests |
|---|---|
| US-01 / RED | Registration associates one protected identity/profile with persistent game state — G01 |
| US-02 / RED | Valid login resumes that identity; invalid authentication cannot — G01 |
| US-03 / RED | Return/restart preserves saved collection, progression and history — G01/G06 |
| US-05 / YELLOW | Another player cannot read/change account-owned state — G01/G07 |
| US-06 / RED | Approved initial collection can build a first valid team; retries do not duplicate — G01/G03 |
| US-09 / RED | List only the caller's owned entries — G02 |
| US-10 / RED | Browse the complete approved available catalogue — G02 |
| US-11 / RED | See image and encounter-influencing characteristics — G02/G04 |
| US-12 / RED | Reachable earned/captured award appears once in collection — G05/G06 |
| US-14 / RED | Create and save a team of owned monsters — G03 |
| US-15 / RED | Replace/remove/reorder preparation members without rewriting history — G03/G06 |
| US-16 / RED | Validity/reasons match approved rules; invalid team cannot start — G03 |
| US-17 / RED | View available wild encounters and permitted characteristics — G04/G07 |
| US-18 / RED | Start selected valid owned team; durable operation exposes admission — G03/G06 |
| US-19 / RED | Server resolves under rules, with reachable success and failure — G04 |
| US-20 / RED | Result details explain outcome and participating team — G04/G06 |
| US-23 / RED | List previous owned encounters after return — G06 |
| US-24 / RED | Read original team/outcome despite later team/content changes — G06 |
| US-25 / YELLOW | Prevent tampering and demonstrate tested restore/reconciliation — G06/G07 |
| US-28 / RED | Core journeys usable through Vue and HTTPS Gateway without technical tools — G07 |



**Owner-scoped GREEN acceptance:** US-08: one permitted Charter persists for its owner, exact retry replays, a different later selection conflicts and foreign mutation fails; prerequisite authenticated Player identity. US-13: authorized successful duplicate grows only that player's same species by1 up to5; exact retry does not grow again; already-at-Bond5 duplicate settles bonus5 once; prerequisites owned species and trusted result/Collection receipt. No starter choice, escape, interactive action, friends or PvP is implicitly included.

**Inferred dependencies:** identity/onboarding US-01/02/06 supports the first team; Collection US-09–11/14–16 supplies validated snapshots to Encounter US-17–19; persisted US-19 drives US-12/20/23/24. US-03/05/25 are cross-cutting integrity. US-28 uses Gateway only. DRAFT-02/49/50 contracts prevent circular reward/resolution planning; DRAFT-12 now requires actual Collection receipts and Player total settlement; DRAFT-54 verifies loss recovery. These links are inferred, not professor-authored.

## 11. Complete D01–D36 audit crosswalk and resolved conflicts

Every prior question/alternative remains in the unchanged original draft. The active treatments below are owner-selected/proposed, never retrospective four-student approval.

| Original decision | Current treatment |
|---|---|
| D01 | Negotiation collection; no release/trade/PvP/turn-based battles |
| D02 | Retryable Player-coordinated identity/Charter/starter onboarding |
| D03 | Fixed Mossgrum/Quillwick/Glimmoth at Bond1, once |
| D04 | Complete ten-species table §3; distinct original images required |
| D05 | Frozen content/rules/snapshots and permanent history |
| D06 | Base integers0–10; exact integer calculation, three axes |
| D07 | First Lead floor1.5base; ordinary non-Lead bases; sum after listed modifiers |
| D08 | Exact seventeen-step order §4.2; Bond floor and explicit trait stages |
| D09 | One-time Charter/+1 mapping; old deferral superseded |
| D10 | Standing0/nondecreasing; Initiate/Envoy/Warden thresholds30/120 inclusive |
| D11 | Complete Steadfast/Mirror/Sway/Pack/Keystone and habitat behavior §4 |
| D12 | **Changed:** species unlock, unique(player,species), no instances |
| D13 | Bond1–5; duplicate+1 capped; bonus floor formula; old deferral superseded |
| D14 | One-to-three distinct owned species; first Lead |
| D15 | **Resolved:** up to five named saved teams per player; no active-team concept; encounters select `teamId`; each team has one to three distinct owned monsters |
| D16 | Immutable actual committed snapshots; later edits affect future only |
| D17 | Three tiers80/100/130, unlocked by Rank, lower tiers retained; exact rarity table |
| D18 | One backend result; gameplay gate releases at result commit, not settlement |
| D19 | Persisted rarity/species/jitter; independent uniform jitter delegated selection |
| D20 | One open sighting and one admitted encounter awaiting result; no reroll/cooldown |
| D21 | Exact wild floor formula plus post-floor jitter; wild traits afterward |
| D22 | >= raw comparison; Steadfast effective flags separate |
| D23 | Versioned frozen draws/inputs/traces; no reroll or reinterpretation |
| D24 | Complete four-label rules including raw all-axis Flawless margin |
| D25 | Accord/Flawless success, Truce neutral, Rebuff failure; exact effects §6 |
| D26 | Base15/10/3/0×Tier; capture only Accord family; runtime Collection max-duplicate bonus5 |
| D27 | Same species Bond growth/cap; already-at-Bond5 extra5; no capacity-instance alternative |
| D28 | **Changed:** actual trusted Collection receipt required before Player total settlement |
| D29 | Immutable participating-team/result history; separate advancing settlement status |
| D30 | Semantic player/encounter dedup, immutable bindings, sequence-aware replay |
| D31 | Durable authenticated REST retry/fetch and local outbox/intents; no synchronous callback dependency |
| D32 | Result complete independent of reward pending; ordered settlement and visible repair state |
| D33 | Scoped service identities and canonical player/result binding |
| D34 | Team-ID multi-team DTOs; checked numeric transport and configured team-count/size bounds |
| D35 | Tested state+ledger+sequence/rules backups and independent-restore repair |
| D36 | No release/trading/PvP/deletion gameplay; revocation/retention engineering policy |

In particular, a generic EffectCommand derived independently at each recipient cannot decide the actual maximum-Bond duplicate bonus. Earlier single-team and owned-instance choices, unspecified Flawless/rank boundaries and “hold gameplay until rewards settle” are superseded. New gameplay uses committed state while ordered effects may lag; this is explicit, not accidental cross-service inconsistency.

## 12. Remaining engineering-only decisions and team checklist

Remaining choices do not change the gameplay above: service JWT audience/scope/delegation provisioning; TLS trust/certificate rotation; canonical JSON/digest algorithm; ID/version encoding; database constraints/locking and outbox worker implementation; durable retry/backoff/alert scheduling; payload/query/rate/retention bounds; unbiased sampler implementation; distinct original image asset production; OpenAPI/runner packaging; backup targets, key lifecycle and operator repair procedure. No numerical gameplay/content source blocker remains after the owner's complete clarification.

- [ ] **Rules/content — all four:** review exact catalogue, Charters, traits, seventeen-step order, tiers and outcomes; retain delegated uniform-jitter selection explicitly.
- [ ] **Mathematics/reachability — Younes/Kumar:** review F01–F04, trait fixtures, positive rarity paths and starter success; approve exact trace fixtures without changing rules to fit code.
- [ ] **Ownership/progression — Iheb/Younes:** approve species unlock, duplicate4→5 versus already5, Rank boundaries and immutable Charter selection.
- [ ] **Contracts/reward consistency — all four:** review resultSeq ordering, trusted actual Collection receipt, Player atomic base+bonus, pending new gameplay and fault tests.
- [ ] **Engineering/operations — Iheb/Asad with service owners:** approve auth/TLS, OpenAPI/API tests, component/integration/Locust plans and tested backup/restore repair.
- [ ] **Four-student signoff — all four:** record exact revision/date; coordinator-level gameplay approval is complete; engineering dependencies and protected Git publication remain separate actions.

| Student | Review decision | Exact revision / date |
|---|---|---|
| Iheb | Owner-selected proposal; no four-student signoff recorded | — |
| Younes | AWAITING | — |
| Kumar | AWAITING | — |
| Asad | AWAITING | — |

## 13. Executed validation and independent QA

This revision is documentation-only. Executed Python checks parsed all ten catalogue rows from this document and recalculated F01–F04, the supplied Steadfast/Pack/Keystone/Mirror/Sway fixtures, Bond/Lead/Rank arithmetic, exact rarity fractions and the legal progression witness through Standing240. All assertions passed. Source checks matched all twenty mandatory IDs against the actual Project backlog and verified all D01–D36 rows; the original draft SHA remained unchanged. `git diff --check` passed. **Independent QA-Security verdict: PASS for this revision’s document completeness, mathematical reference validation and abstract protocol model only.** QA independently verified the exact ten-species owner table, seventeen-step order, all four outcome/trait fixtures, Bond/Rank boundaries, rarity probabilities and legal progression witnesses (including Standing240 and the unchanged-starter Rank3 path at125). It rechecked the final tier-bound PlayerSnapshot, immutable Result/policy digest scope, decimal-string Standing transport, species-unlock contracts, twenty official story classifications, all thirty-six audit entries, six unchecked approval groups, local links and preserved original SHA.

QA also executed an in-memory protocol model: sequence gaps do not mutate state; missing/forged receipts and unauthorized callers do not apply rewards; receipt replay after simulated acknowledgement loss is stable; changed bindings conflict; zero/no-capture results advance ordering. The Bond4/two-Tier1-Accord case advances Bond4→5→5 and Standing30→55 exactly once, including the single +5 entitlement. These are model checks, **not** tests of implemented SQL transactions, HTTP endpoints or actual process crashes. An earlier document PASS was not substituted for this review. Runtime/service/component/load execution is NOT TESTED; no gameplay code, migration, commit, push or publication is performed. No four-student approval or final professor compliance is claimed.

## 14. Coordinator approval and implementation dependencies

IHEB approved this complete v1.0 baseline on 2026-11-10. Historical proposal/QA wording above records the review process and is not an outstanding coordinator-approval gate. The unchecked team checklist remains a review checklist, not evidence of individual approval. Gameplay implementation is no longer blocked by coordinator-level approval.

Player may implement local Charter persistence, Standing storage and derived Rank independently. Trusted reward mutation still depends on authenticated Collection receipts, immutable Encounter results, shared policy digests and sequence-order contracts; onboarding completion depends on a real Collection starter receipt. These are engineering integration dependencies, not missing gameplay decisions. No teammate implementation is assumed.
