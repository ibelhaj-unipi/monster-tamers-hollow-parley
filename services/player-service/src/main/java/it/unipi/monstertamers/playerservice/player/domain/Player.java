package it.unipi.monstertamers.playerservice.player.domain;

import java.time.OffsetDateTime;
import java.util.UUID;

public record Player(
		UUID playerId,
		String oidcIssuer,
		String oidcSubject,
		String displayName,
		OffsetDateTime createdAt,
		OffsetDateTime updatedAt) {
}