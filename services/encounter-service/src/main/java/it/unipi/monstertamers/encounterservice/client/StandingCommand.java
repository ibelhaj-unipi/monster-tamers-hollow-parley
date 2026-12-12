package it.unipi.monstertamers.encounterservice.client;

import java.util.UUID;

/** Same fields as Player's StandingCommand; Encounter never sends Standing amounts or Rank. */
public record StandingCommand(UUID playerId, UUID encounterId, String resultSeq, String resultDigest,
		String rulesVersion, String policyDigest, String outcome, int tier, UUID speciesId, UUID collectionReceiptId,
		String collectionReceiptDigest) {
}
