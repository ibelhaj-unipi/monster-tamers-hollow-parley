package it.unipi.monstertamers.encounterservice.client;

import java.util.UUID;

/** Collection's proposed PUT /internal/v1/encounter-captures/{encounterId} body. */
public record CaptureCommand(UUID playerId, UUID encounterId, String resultSeq, String resultDigest,
		String rulesVersion, String policyDigest, String outcome, int tier, UUID speciesId) {
}
