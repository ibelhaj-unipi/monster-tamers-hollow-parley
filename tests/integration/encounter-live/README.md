# Encounter live admission and settlement

Opt-in check that Encounter's player-bound credentials and clients complete a real admission and ordered settlement against live Player and Collection HTTPS providers. The Encounter settlement worker stays disabled.

## Run

```bash
revision=$(git rev-parse HEAD)
bash tests/integration/encounter-live/run.sh "$revision"
```

Requires Git, Bash, Docker (Linux containers) and the pinned acceptance harness from `test/exact-collection-acceptance` (`e33ff1cac0e6ae7bce5bd7f7ecf0e8dab3ec2dfa`). Uncommitted Encounter client changes are excluded; commit first.

## Coverage

- Player-bound token directories isolate Alice and Bob (`<playerId>.jwt`).
- Real `POST /internal/v1/player-snapshots` and `POST /internal/v1/team-snapshots`.
- Wrong `player_id` binding is rejected.
- Capture `SEQUENCE_GAP` leaves later results pending until sequence order is restored.
- Capture and Standing PUT/GET replay after Collection restart with identical receipts.
- Standing cites the Collection receipt digest; a second ordered settlement continues from the first Standing.

See [live settlement enablement](../../../docs/encounter-service/live-settlement.md).
