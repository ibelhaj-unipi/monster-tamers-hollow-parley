# Player encounter snapshot

The Encounter Service calls `POST /internal/v1/player-snapshots` over verified
HTTPS with `Idempotency-Key: player-snapshot:<encounterId>` and JSON fields
`encounterId`, `playerId`, `tier` and `rulesVersion`. It must present a signed
token with the configured Encounter subject and client ID, Player's public
and internal audiences, `player:snapshot:write`, and a `player_id` claim
matching the body. The snapshot scope is separate from Standing scopes.

A ready Player with a Charter and a tier unlocked by committed Standing
receives HTTP 201 and a frozen snapshot. HTTP 200 returns the same snapshot
for an exact replay, even after Standing changes. Changed inputs or key reuse
return 409. An incomplete onboarding or locked tier returns 422. A missing
or mismatched player binding returns 403. No public Gateway route is needed.

The response matches the Encounter consumer fields: `snapshotId`,
`encounterId`, `playerId`, `tier`, `charter`, `charterVersion`, `standing`,
`rank`, `progressionVersion`, `playerAppliedResultSeq` and `rulesVersion`.
Standing and applied sequence are canonical decimal strings. The immutable
Charter selection has version `"1"`.
