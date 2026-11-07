package it.unipi.monstertamers.playerservice.player.api;

import java.util.UUID;

public record PlayerProfileResponse(UUID playerId, String displayName) {
}