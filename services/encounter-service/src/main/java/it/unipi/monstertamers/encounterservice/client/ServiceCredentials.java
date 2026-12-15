package it.unipi.monstertamers.encounterservice.client;

import java.util.UUID;

/**
 * Service credential for outbound internal calls. Internal routes require recipient-audience service JWTs bound to the
 * acting player, hence the player id parameter.
 */
public interface ServiceCredentials {

	String COLLECTION = "collection";
	String PLAYER = "player";

	/** @return a bearer token value (without the "Bearer " prefix) */
	String bearer(String target, UUID playerId);

}
