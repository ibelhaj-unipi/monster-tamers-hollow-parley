# Encounter service credentials: integration handoff

The providers and Player receipt consumer are implemented. Production issuance of player-bound service JWTs remains unresolved in ADR-0001 Q7 (#5). Keep live Encounter settlement disabled until issuance and the complete admission/settlement loop pass acceptance.

## Required recipient contracts

Every call below requires verified HTTPS, the configured issuer and signature, both the recipient's public and internal audiences, the configured Encounter `azp` and service-account `sub`, and valid `exp`/`iat`. Expiration and future issuance allow at most 30 seconds of skew. The signed `player_id` must be a canonical lowercase UUID string matching the request or stored receipt owner.

| Recipient operation | Scope |
| --- | --- |
| Player `POST /internal/v1/player-snapshots` | `player:snapshot:write` |
| Player `PUT /internal/v1/encounter-standing/{encounterId}` | `player:standing:write` |
| Player `GET /internal/v1/encounter-standing/{encounterId}` | `player:standing:read` |
| Collection `POST /internal/v1/team-snapshots` | `collection:team-snapshot:read` |
| Collection `PUT /internal/v1/encounter-captures/{encounterId}` | `collection:capture:write` |
| Collection `GET /internal/v1/encounter-captures/{encounterId}` as Encounter | `collection:capture:read` |

Use the configured audience strings, not assumed client names. Collection snapshot requests now include `teamId` and `expectedTeamVersion`; Encounter admission also requires the selected `teamId`. The proposed ADR's `collection:team-snapshot:write` scope is stale: the actual provider requires `:read`.

Player's separate Collection receipt-read identity uses Collection's configured receipt caller and `collection:capture:read`. That read-only identity is intentionally not player-bound. Collection's calls to Player onboarding source use a different caller and scope; they are not covered by the Encounter tokens above.

## Issuance decision needed

The identity/Gateway owner (`amehmood12`), Encounter owner and Player owner must choose and verify the issuance mechanism before production implementation. Record the issuer endpoint, authenticated caller, authorization proof for the requested player, returned claims, renewal behavior and signing-key/TLS rotation in ADR-0001. No new issuer endpoint is assumed here.

Ordinary client credentials cannot vary `player_id` per request. A static player mapper on a shared service account cannot support multiple players. Standard token exchange also cannot be assumed compatible: check whether its resulting `sub`, `azp`, audiences and scopes preserve the service identity required by both providers.

The authenticated browser identity must resolve through Player to its canonical UUID before admission. A caller-supplied UUID or header alone does not authorize token issuance. Settlement renewal must work from durable Encounter work after a browser logs out or its token expires; keeping browser access tokens in the settlement ledger is not a solution.

Encounter already exposes `ServiceCredentials.bearer(target, playerId)`. Its current `FileServiceCredentials` reads one file per recipient and ignores the player argument. Treat this as a temporary adapter: do not activate a multi-player worker by repeatedly replacing one shared file. A replacement must isolate credentials by recipient and player, handle expiration and concurrent calls, and fail closed on issuance/TLS errors. Existing signed player binding and caller checks remain in the recipients.

## Acceptance before activation

1. Admit two different players using real identity-issued credentials and real Player/Collection snapshots. Verify each selected team and frozen snapshot.
2. Exchange the credentials between players: both providers reject the calls and persist no effects. Browser tokens and incorrect caller, audience, scope or timestamps are rejected too.
3. Settle both encounters through Collection and Player, then replay and race the same commands. Receipts stay immutable and effects occur once.
4. Restart Encounter between capture commit and Standing settlement. Renew expired service credentials and finish the durable work without an active browser session or duplicate effects.
5. Reject untrusted/wrong-host certificates. Verify signing-key and credential renewal without accepting stale or wrongly bound tokens.

The real HTTPS fixture in [collection-capture-integration.md](collection-capture-integration.md) already verifies provider binding, receipt consumption, canonical team reads and recovery using a controlled test issuer. It does not establish production issuance or replace this acceptance run.
