package it.unipi.monstertamers.encounterservice.persistence;

import java.util.UUID;

public record SettlementIntent(UUID encounterId, UUID playerId, long resultSeq, String captureCommandJson,
		String collectionReceiptJson, String collectionReceiptDigest, String standingCommandJson,
		String standingReceiptJson, String status, int attempts, UUID leaseId) {

	public static final String PENDING = "PENDING";
	public static final String RECONCILED = "RECONCILED";
	public static final String REQUIRES_REVIEW = "REQUIRES_REVIEW";

}
