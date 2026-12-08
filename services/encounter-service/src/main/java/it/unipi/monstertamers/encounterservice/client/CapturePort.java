package it.unipi.monstertamers.encounterservice.client;

public interface CapturePort {

	/** Idempotent PUT of the immutable capture command; replay returns the same receipt. */
	CollectionReceipt put(CaptureCommand command);

}
