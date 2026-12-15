package it.unipi.monstertamers.encounterservice.client;

import java.time.Instant;
import java.util.Arrays;

import it.unipi.monstertamers.encounterservice.Json;

/** Digest of a Collection receipt, computed exactly as Player's verifier does. */
public final class ReceiptDigests {

	private ReceiptDigests() {
	}

	public static String collectionReceipt(CollectionReceipt receipt) {
		CollectionReceipt.BonusEntitlement bonus = receipt.bonusEntitlement();
		return digest(receipt.receiptId(), receipt.playerId(), receipt.encounterId(), receipt.resultSeq(),
				receipt.resultDigest(), receipt.rulesVersion(), receipt.policyDigest(), receipt.outcome(),
				receipt.tier(), receipt.speciesId(), receipt.decision(), receipt.bondBefore(), receipt.bondAfter(),
				bonus.entitlementId(), bonus.kind(), bonus.standingAmount(), receipt.collectionVersion(),
				Instant.parse(receipt.committedAt()).toString());
	}

	private static String digest(Object... values) {
		var strings = Arrays.stream(values).map(value -> value == null ? null : value.toString()).toList();
		return Json.sha256(Json.MAPPER.writeValueAsString(strings));
	}

}
