package it.unipi.monstertamers.encounterservice.client;

/** Collection's proposed POST /internal/v1/team-snapshots. */
public interface TeamSnapshotPort {

	/** @throws RemoteCallException for rejections (409/422) and technical failures alike */
	TeamSnapshot snapshot(TeamSnapshotRequest request);

}
