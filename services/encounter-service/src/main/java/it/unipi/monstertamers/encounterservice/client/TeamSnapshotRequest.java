package it.unipi.monstertamers.encounterservice.client;

import java.util.UUID;

public record TeamSnapshotRequest(UUID encounterId, UUID playerId, String expectedTeamVersion, String rulesVersion) {
}
