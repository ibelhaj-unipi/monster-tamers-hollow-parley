package it.unipi.monstertamers.playerservice.reward;

import java.util.UUID;

public record StandingCommand(UUID playerId, UUID encounterId, String resultSeq, String resultDigest,
        String rulesVersion, String policyDigest, String outcome, int tier, UUID speciesId,
        UUID collectionReceiptId, String collectionReceiptDigest) { }
