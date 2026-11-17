# Player reward settlement

## Scope and design

Player owns Standing, derived Rank and its settlement ledger. This increment implements the approved Hollow Parley v1.0 §7–8 protocol and supports persistent progress/account protection (US-03, US-05, US-25; DRAFT-06/12). The acceptance tests below are project-derived.

Architect review approved the design before implementation:

- Authenticate internal requests using the existing JWT signature/issuer/time/Player-audience checks plus the internal audience, configured Encounter client and subject, operation scope and signed `player_id` binding. Require HTTPS. Ordinary player requests cannot grant rewards.
- Fetch Collection's actual capture receipt from a configured HTTPS origin with a service credential. Validate every result/player/policy binding, receipt digest and capture/Bond decision. Never treat an absent receipt as bonus permission.
- Check durable replay before remote calls. For a fresh command, verify the receipt outside the database transaction, then call a migrator-owned settlement function. The function locks the player's state, rechecks replay, enforces contiguous sequence, derives the delta and updates state plus ledger atomically. Runtime receives EXECUTE/SELECT privileges; direct Standing updates remain denied.
- Apply base Standing and the verified zero-or-five bonus together. Save the original response so a retry after a lost acknowledgement returns the same receipt.
- Keep Collection and Encounter implementations unchanged. Controlled HTTPS fixtures exercise the consumer contract locally.

Positive tests: all outcome/tier rewards; new capture, duplicate Bond growth and maximum-Bond bonus; Rank boundaries; exact replay after policy/provider changes; concurrent duplicate and distinct commands; persisted receipt read after restart.

Negative tests: unauthenticated/user/wrong-client/audience/scope/player requests; plaintext transport; unknown fields or arbitrary amounts; mismatched receipt/result/player/policy; invalid Bond transitions/bonus kind; missing or unavailable Collection; changed command, reused entitlement and sequence gaps; direct database UPDATE/INSERT/DELETE/DDL outside runtime grants. Failed settlement must leave both Standing and receipt state unchanged.

## JWT timestamps

The shared authentication converter runs `RequiredJwtTimestampValidator` after the existing signature, issuer and audience checks and before creating authentication for any public or internal route. It requires valid `exp` and `iat`, with expiration after issuance, and applies a 30-second tolerance to expiration, future issuance and optional `nbf`. Missing or malformed claims return 401. Exact 30-second boundaries are covered with a fixed clock; signed-JWT filter-chain tests cover both permitted and rejected cases.

Subject, internal audience, Encounter client/subject, scope and signed player identity checks are unchanged. The live HTTPS/PostgreSQL test verifies that rejected requests leave Standing, result sequence and receipts unchanged, then runs the existing valid settlement/replay Postman collection and restart checks. Collection receipt retrieval and database migrations are unchanged.

PR #12 already enforces the same timestamp policy inline. When its branch is updated later, reconcile the shared security configuration around the centralized validator while preserving onboarding authorization. This correction does not resolve identity ADR Q7 or implement the separate certificate-pinning milestone.

## Integration

Encounter calls `PUT /internal/v1/encounter-standing/{encounterId}` with the rulebook's StandingCommand. Player reads Collection's `GET /internal/v1/encounter-captures/{encounterId}` and exposes a service-only GET for the committed StandingReceipt. The Gateway must not route `/internal/**`. These contracts do not require implementing either provider in this branch.

### Collection receipt digest

`collectionReceiptDigest` is the lowercase hexadecimal SHA-256 of a UTF-8 JSON array. JSON uses no insignificant whitespace. Every non-null item is a string, including UUIDs, tier, Bond values and Standing amounts; an absent Bond is JSON `null`. UUIDs use their lowercase hyphenated form. `committedAt` is parsed as an RFC 3339 instant and normalized with Java `Instant.toString()` before hashing.

The array order is:

`receiptId, playerId, encounterId, resultSeq, resultDigest, rulesVersion, policyDigest, outcome, tier, speciesId, decision, bondBefore, bondAfter, entitlementId, entitlementKind, entitlementStandingAmount, collectionVersion, committedAt`.

Cross-language test vector:

```text
["11111111-1111-1111-1111-111111111111","22222222-2222-2222-2222-222222222222","33333333-3333-3333-3333-333333333333","7","aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","hollow-parley-v1","bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb","ACCORD","2","44444444-4444-4444-4444-444444444444","NEW_SPECIES",null,"1","55555555-5555-5555-5555-555555555555","NONE","0","collection-v1","2026-11-10T00:00:00Z"]
SHA-256: a5d9dd1bc8e35a0e203dc12d1f2466101836a532e915e21a72f21be3ac3bb0ee
```

## Verification

On 2026-11-10, `./mvnw -B clean verify spotbugs:check` completed with 56 tests, no failures and no SpotBugs findings. Two opt-in live tests were skipped by the default suite. The reward-specific live test was then enabled against disposable HTTPS JWKS and Collection fixtures plus PostgreSQL. Its Postman collection completed 18 requests and 27 assertions with no failures, and the test verified the same receipt and Standing 54 after an application restart.

The five Compose configuration tests passed, `docker compose --env-file .env.example config --quiet` succeeded, and the Player OpenAPI passed OpenAPI 3.1 validation. Runtime tests confirmed that the application role cannot update Standing or insert receipts directly; settlement is available only through the migrator-owned database function.
