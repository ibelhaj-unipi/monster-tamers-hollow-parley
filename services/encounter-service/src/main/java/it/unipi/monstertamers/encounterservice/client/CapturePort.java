package it.unipi.monstertamers.encounterservice.client;

import java.util.UUID;

public interface CapturePort {

	/** Idempotent PUT of the immutable capture command; replay returns the same receipt. */
	CollectionReceipt put(CaptureCommand command);

	/**
	 * GET the stored receipt for recovery after a lost PUT acknowledgement. Absent receipts surface as a remote
	 * failure so the intent stays pending.
	 */
	CollectionReceipt get(UUID encounterId, UUID playerId);

}
