package it.unipi.monstertamers.playerservice.reward;

import java.util.UUID;

public record CollectionReceipt(UUID receiptId, UUID playerId, UUID encounterId, String resultSeq,
        String resultDigest, String rulesVersion, String policyDigest, String outcome, int tier,
        UUID speciesId, String decision, Integer bondBefore, Integer bondAfter,
        BonusEntitlement bonusEntitlement, String collectionVersion, String committedAt) {
    public record BonusEntitlement(UUID entitlementId, String kind, String standingAmount) { }
}
