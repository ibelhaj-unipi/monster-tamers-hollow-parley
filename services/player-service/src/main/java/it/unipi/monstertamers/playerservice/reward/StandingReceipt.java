package it.unipi.monstertamers.playerservice.reward;

import java.util.UUID;

public record StandingReceipt(UUID receiptId, UUID playerId, UUID encounterId, String resultSeq,
        String resultDigest, UUID collectionReceiptId, String collectionReceiptDigest, UUID entitlementId,
        String baseStanding, String bonusStanding, String totalStanding, String standingBefore,
        String standingAfter, int rankAfter, UUID progressionVersion, String committedAt) { }
