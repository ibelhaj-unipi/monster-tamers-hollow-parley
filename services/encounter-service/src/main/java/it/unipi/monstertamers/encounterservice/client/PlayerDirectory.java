package it.unipi.monstertamers.encounterservice.client;

/** Maps the caller's token to Player's canonical state via GET /api/v1/players/me/state. */
public interface PlayerDirectory {

	/**
	 * @param authorizationHeader the caller's Authorization header, forwarded unchanged
	 * @throws RemoteCallException when Player rejects the token, has no such player, or is unavailable
	 */
	PlayerState state(String authorizationHeader);

}
