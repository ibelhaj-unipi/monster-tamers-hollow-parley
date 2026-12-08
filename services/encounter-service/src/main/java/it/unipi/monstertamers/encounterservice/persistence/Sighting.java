package it.unipi.monstertamers.encounterservice.persistence;

import java.time.Instant;
import java.util.UUID;

import it.unipi.monstertamers.encounterservice.rules.Rarity;
import it.unipi.monstertamers.encounterservice.rules.Stats;

/** A persisted draw. The jitter vector is hidden: it is never part of the public OPEN representation. */
public record Sighting(UUID sightingId, UUID playerId, int sightingVersion, UUID speciesId, Rarity rarity, int tier,
		String rulesVersion, String contentVersion, Stats jitter, String status, Instant createdAt) {

	public static final String OPEN = "OPEN";
	public static final String RESERVED = "RESERVED";
	public static final String CONSUMED = "CONSUMED";

}
