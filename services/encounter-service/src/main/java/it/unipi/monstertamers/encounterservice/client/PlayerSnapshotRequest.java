package it.unipi.monstertamers.encounterservice.client;

import java.util.UUID;

public record PlayerSnapshotRequest(UUID encounterId, UUID playerId, int tier, String rulesVersion) {
}
