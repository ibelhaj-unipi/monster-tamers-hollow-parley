package it.unipi.monstertamers.collectionservice.security;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;

public final class ActingPlayer {
	private ActingPlayer() { }

	public static void require(Jwt token, UUID playerId) {
		if (!playerId.toString().equals(token.getClaims().get("player_id"))) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Player binding required");
		}
	}
}
