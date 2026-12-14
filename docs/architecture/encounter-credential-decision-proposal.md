# Encounter player-bound credentials — Q7 proposal

Status: draft proposal for Asad, Kumar and Iheb, supporting [issue #18](https://github.com/ibelhaj-unipi/monster-tamers-hollow-parley/issues/18) and identity PR #5. Based on main `9396cd5` and #5 head `07a581c`. No issuance mechanism is approved or implemented by this document. [PR #55](https://github.com/ibelhaj-unipi/monster-tamers-hollow-parley/pull/55) verifies the recipient contracts with a controlled issuer.

## Decision to make

Recommend a Keycloak extension that issues player-bound service tokens and persists a bounded delegation for recovery. Keep the existing Player and Collection authorization contracts. First prove the extension against the demo's Keycloak 26.3.3; its grant protocol, deployment packaging and persistence still need design and owner approval. No new HTTP endpoint is assumed here.

| Option | Current fit | Decision |
| --- | --- | --- |
| Ordinary client credentials or a static player mapper | One service account cannot safely vary players across concurrent calls. | Insufficient. |
| Standard user-token exchange | Must prove the resulting service-account `sub`, Encounter `azp`, audiences and scopes. Renewal after browser logout also remains unresolved. | Consider only after a real-provider claim and recovery probe; do not assume compatibility. |
| Keycloak extension with durable delegation | Can preserve the existing issuer and configured service identity while binding each issued token to an authorized player. Requires identity-owned implementation and storage. | Recommended proof of concept. |
| Remove `player_id` and trust service identity plus source lookups | Changes both recipients' security contracts and requires authoritative lookup APIs that are not all implemented. | Separate coordinated redesign; not a shortcut for the current milestone. |

Do not give Encounter the realm signing key, mutate one shared account's player mapper, or treat a supplied UUID/header as authorization.

## Authorization and recovery protocol to specify

1. Authenticate Encounter as its configured confidential client over verified HTTPS. Keep identity-provider credentials separate from recipient bearer tokens.
2. During admission, independently validate the browser token and resolve its canonical UUID through authenticated Player `GET /api/v1/players/me/state`. The issuer must establish that mapping itself or validate an agreed trusted proof. An assertion from Encounter containing only `playerId` is insufficient. An unknown user is not provisioned by this lookup.
3. Reserve the existing Encounter operation/encounter identifiers. Create a durable delegation bound immutably to the authenticated client, canonical player and reservation. Bind creation to an idempotency key and reject conflicting identities or reservations. Return a handle usable only with the same authenticated client. The create/recovery protocol must specify how a lost acknowledgement is recovered before implementation.
4. Mint short-lived tokens only for server-allowed operations and audiences. The issuer, not the request, selects service-account `sub` and `azp`. Require valid `exp` and `iat`, `exp > iat`, and the recipient's exact 30-second timestamp tolerance. Proposed token lifetime: at most five minutes; renew before expiry rather than treating clock tolerance as extra lifetime.
5. Persist the delegation handle with Encounter's operation and durable settlement work, not the browser token. After restart or browser logout, authenticated Encounter can renew for that same delegation while its approved recovery lifetime remains valid. A different client/player/reservation cannot reuse it. Identity owns delegation persistence; services never query each other's databases.
6. Define completion, abandoned-admission cleanup, revocation and maximum recovery lifetime with the owners. Expired/revoked delegation must not silently fall back to a shared token or rebind to another player. Existing JWTs remain usable until expiry unless recipients gain an explicitly agreed revocation check. Failure leaves technical work pending; it does not become a gameplay outcome.

The issuer may need new proof/lifecycle APIs; those are dependencies to agree, not existing Encounter endpoints. Main currently exposes public Encounter operations, not the ADR's proposed authenticated internal result lookup.

Current recipients enforce player binding, not a signed encounter-specific claim. A delegation tied to one encounter therefore does **not** make its resulting token encounter-limited at those recipients. Preserve that distinction; stronger per-encounter enforcement requires a separately reviewed recipient contract change.

## Encounter changes required after agreement

[`ServiceCredentials.bearer(target, playerId)`](../../services/encounter-service/src/main/java/it/unipi/monstertamers/encounterservice/client/ServiceCredentials.java) has neither operation nor delegation context. [`FileServiceCredentials`](../../services/encounter-service/src/main/java/it/unipi/monstertamers/encounterservice/client/FileServiceCredentials.java) ignores `playerId` and reads one file per recipient. It cannot provide this multi-player protocol.

Kumar's unmerged [candidate `4c0e01b`](https://github.com/ibelhaj-unipi/monster-tamers-hollow-parley/commit/4c0e01bf5bfc049c0005d7286dbb1d8b7e2a66e0) adds per-player token directories and receipt recovery work. Its documentation still leaves production issuance as an identity decision. Those adapter changes can support controlled acceptance without replacing the Q7 issuance/delegation decision. This proposal does not review or certify that candidate's implementation or test results.

Introduce an operation-aware credential request carrying the player and durable delegation/reservation context. Create/recover delegation before snapshot calls; persist its association with the operation and settlement work. Do not retain browser bearer tokens in those records. The four existing clients need these operation mappings:

| Caller operation | Recipient route | Exact scope |
| --- | --- | --- |
| Player snapshot | `POST /internal/v1/player-snapshots` | `player:snapshot:write` |
| Team snapshot | `POST /internal/v1/team-snapshots` | `collection:team-snapshot:read` |
| Capture settlement | `PUT /internal/v1/encounter-captures/{encounterId}` | `collection:capture:write` |
| Standing settlement | `PUT /internal/v1/encounter-standing/{encounterId}` | `player:standing:write` |

Receipt GETs, if used, require their respective `player:standing:read` or `collection:capture:read` scope. Player's separate Collection receipt-reader identity remains unchanged. Each operation token needs the recipient's configured public **and** internal audiences, the configured Encounter caller and matching canonical `player_id`; it must not accumulate other operations' scopes.

Partition any cache by issuer, authenticated client, delegation, player and operation. Bound token acquisition timeouts and concurrent refreshes; never reuse an expired token after refresh failure. Recipients continue validating signatures and claims independently. Keep the existing worker disabled until the real-provider acceptance passes.

## Owner handoff and acceptance

| Owner | Concrete deliverable |
| --- | --- |
| Asad — identity/Gateway | Choose the mechanism in #5; specify request authentication, binding proof, exact output claims, delegation lifecycle and storage, renewal/replay errors and key/TLS rotation. Demonstrate two users on the deployed Keycloak version. |
| Kumar — Encounter | Add the agreed credential context and durable delegation linkage; recover admission/settlement without stored browser tokens; implement isolated concurrent renewal. |
| Iheb + Younes — recipients | Verify issued tokens through actual filters without relaxing caller, player, timestamp, audience, scope or TLS checks. Agree explicitly on any additional internal lookup API. |

Before enabling the worker, prove two-player admission with real snapshots and issued tokens; reject swapped players, clients, operations and delegation handles without effects; reject wrong audiences/scopes and malformed/missing/expired/future timestamps; recover lost creation acknowledgements; expire tokens and log out, then restart Encounter between capture commit and Standing settlement; race replays and verify immutable receipts and one effect. Restart the identity store and prove delegation persistence. Reject wrong-host/untrusted TLS and exercise signing-key rotation. Include real browser login separately from the service probes.

Merge/review of #55's independent receipt tests can proceed separately. This proposal changes no production code, recipient contract, realm configuration or feature flag.
