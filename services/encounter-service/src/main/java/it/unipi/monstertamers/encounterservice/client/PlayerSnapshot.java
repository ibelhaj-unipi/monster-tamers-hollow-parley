package it.unipi.monstertamers.encounterservice.client;

import java.util.UUID;

import it.unipi.monstertamers.encounterservice.rules.Charter;

/** Frozen committed Player state (rules section 8.2); Standing is a canonical decimal string. */
public record PlayerSnapshot(UUID snapshotId, UUID encounterId, UUID playerId, int tier, Charter charter,
		String charterVersion, String standing, int rank, String progressionVersion, String playerAppliedResultSeq,
		String rulesVersion) {
}
