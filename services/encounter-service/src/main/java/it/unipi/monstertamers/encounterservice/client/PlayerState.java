package it.unipi.monstertamers.encounterservice.client;

import java.util.UUID;

/** Committed Player state used for identity mapping and tier unlock (rank from committed Standing). */
public record PlayerState(UUID playerId, String standing, int rank, String charter, String onboardingStatus,
		String rulesVersion) {
}
