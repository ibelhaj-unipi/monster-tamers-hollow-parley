package it.unipi.monstertamers.encounterservice.client;

import java.util.UUID;

public record TeamSnapshotRequest(UUID encounterId, UUID playerId, UUID teamId, String expectedTeamVersion, String rulesVersion) {
}
