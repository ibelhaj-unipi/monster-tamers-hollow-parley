package it.unipi.monstertamers.encounterservice;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Rules/content versions, shared policy digest, remote service origins and settlement worker tuning. */
@ConfigurationProperties("encounter")
public record EncounterProperties(
		@DefaultValue("v1.0") String rulesVersion,
		@DefaultValue("v1.0") String contentVersion,
		String policyDigest,
		@DefaultValue Remote collection,
		@DefaultValue Remote player,
		@DefaultValue Settlement settlement,
		@DefaultValue("120") int admissionTimeoutSeconds) {

	public EncounterProperties {
		if (policyDigest == null || !policyDigest.matches("[0-9a-f]{64}")) {
			throw new IllegalArgumentException("encounter.policy-digest must be a lowercase SHA-256 hex digest");
		}
	}

	/**
	 * Remote service origin; blank origin means the dependency is not configured (technical 503, never Rebuff).
	 * Prefer {@code tokenDirectory} with {@code <playerId>.jwt} files for player-bound credentials; {@code tokenFile}
	 * remains a single-file fixture fallback.
	 */
	public record Remote(@DefaultValue("") String origin, @DefaultValue("") String certificate,
			@DefaultValue("") String tokenFile, @DefaultValue("") String tokenDirectory) {
	}

	public record Settlement(@DefaultValue("false") boolean workerEnabled, @DefaultValue("5000") long intervalMillis,
			@DefaultValue("10") int batchSize) {
	}

}
