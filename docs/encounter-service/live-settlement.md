# Encounter live settlement

Live settlement stays **off** until admission and settlement acceptance passes against real Player and Collection providers with player-bound credentials.

## What must pass first

1. Encounter unit and persistence checks (`sh ./mvnw -B verify` in `services/encounter-service`), including lease fencing, ordered settlement, retries and GET recovery after a lost acknowledgement.
2. [Named teams and capture](../../tests/integration/collection-gameplay/README.md#2-named-teams-and-capture) with the player-bound token directory.
3. [Encounter live admission and settlement](../../tests/integration/encounter-live/README.md): real Player and Collection snapshots, capture and Standing receipts, ordering, replay and recovery. Worker remains disabled in that check.
4. [Engine and worker acceptance](workflow-acceptance.md): real admission/rules, persisted results, lost acknowledgements and worker process restart against real Player and Collection services.
5. The Q7 issuance decision in #18/#58 and real identity-issued two-player credentials, including renewal after logout/restart. Controlled-issuer test results do not satisfy this production gate.

Production issuance of player-bound service JWTs remains an identity decision. Per-player files support controlled acceptance; the adapter does not mint or renew them. Compose mounts `ENCOUNTER_TOKEN_DIRECTORY` at `/run/encounter-auth` and points the service at the `collection` and `player` subdirectories:

| Setting | Path pattern |
| --- | --- |
| `ENCOUNTER_COLLECTION_TOKEN_DIRECTORY` | `/run/encounter-auth/collection/<playerId>.jwt` with Collection scopes |
| `ENCOUNTER_PLAYER_TOKEN_DIRECTORY` | `/run/encounter-auth/player/<playerId>.jwt` with Player snapshot and Standing scopes |

Required scopes are listed in the [credential handoff](../player-service/encounter-credentials.md) when that document is present on the branch; otherwise use:

- Collection: `collection:team-snapshot:read`, `collection:capture:write`, `collection:capture:read`
- Player: `player:snapshot:write`, `player:standing:write`, `player:standing:read`

Each JWT must carry the acting `player_id`, Encounter `azp`/`sub`, and both public and internal audiences for the recipient.

## Enable after acceptance

Record the passing revision, Collection and Player image digests, and sanitized evidence. Then set:

```sh
ENCOUNTER_SETTLEMENT_WORKER_ENABLED=true
```

Default remains `false` in `application.properties` and `compose.encounter.yaml`. Do not flip the worker on by replacing one shared token file for multiple players.

## Settlement path (unchanged)

E1 records the immutable result and a pending intent. The worker (when enabled) claims with a lease, PUTs capture to Collection (GET recovers a lost ACK), stores the receipt, PUTs Standing to Player citing the Collection receipt digest (GET recovers similarly), then marks `RECONCILED`. `SEQUENCE_GAP` and outages stay pending with backoff; contradictory receipts go to `REQUIRES_REVIEW`.
