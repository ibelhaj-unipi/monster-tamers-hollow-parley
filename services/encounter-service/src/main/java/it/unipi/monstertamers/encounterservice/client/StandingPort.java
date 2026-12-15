package it.unipi.monstertamers.encounterservice.client;

import java.util.UUID;

public interface StandingPort {

	/** Idempotent PUT /internal/v1/encounter-standing/{encounterId}. */
	StandingReceipt put(StandingCommand command);

	/** GET the stored Standing receipt for recovery after a lost PUT acknowledgement. */
	StandingReceipt get(UUID encounterId, UUID playerId);

}
