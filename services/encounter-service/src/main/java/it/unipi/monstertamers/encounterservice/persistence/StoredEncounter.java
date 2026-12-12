package it.unipi.monstertamers.encounterservice.persistence;

import java.time.Instant;
import java.util.UUID;

/** A committed immutable result plus the receipt-derived settlement projection. */
public record StoredEncounter(UUID encounterId, UUID playerId, long resultSeq, String rulesVersion,
		String contentVersion, String policyDigest, String resultDigest, int tier, UUID wildSpeciesId, String outcome,
		String detailsJson, String effectsStatus, Instant recordedAt, String collectionReceiptId,
		String standingReceiptId) {
}
