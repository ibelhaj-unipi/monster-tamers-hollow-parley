package it.unipi.monstertamers.encounterservice.client;

public interface StandingPort {

	/** Idempotent PUT /internal/v1/encounter-standing/{encounterId}. */
	StandingReceipt put(StandingCommand command);

}
