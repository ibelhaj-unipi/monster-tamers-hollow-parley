package it.unipi.monstertamers.encounterservice.client;

/** Player's proposed POST /internal/v1/player-snapshots. */
public interface PlayerSnapshotPort {

	PlayerSnapshot snapshot(PlayerSnapshotRequest request);

}
