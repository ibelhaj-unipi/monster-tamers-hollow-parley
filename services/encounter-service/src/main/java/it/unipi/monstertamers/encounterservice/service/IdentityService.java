package it.unipi.monstertamers.encounterservice.service;

import java.math.BigInteger;

import org.springframework.stereotype.Service;

import it.unipi.monstertamers.encounterservice.api.ApiException;
import it.unipi.monstertamers.encounterservice.client.PlayerDirectory;
import it.unipi.monstertamers.encounterservice.client.PlayerState;
import it.unipi.monstertamers.encounterservice.client.RemoteCallException;
import it.unipi.monstertamers.encounterservice.persistence.PlayerBindingRepository;
import it.unipi.monstertamers.encounterservice.rules.Tiers;

/** Identity comes from the JWT iss+sub; Player maps it to the canonical playerId and supplies committed Rank. */
@Service
public class IdentityService {

	private final PlayerDirectory directory;
	private final PlayerBindingRepository bindings;

	public IdentityService(PlayerDirectory directory, PlayerBindingRepository bindings) {
		this.directory = directory;
		this.bindings = bindings;
	}

	public PlayerContext resolve(String issuer, String subject, String authorizationHeader) {
		PlayerState state;
		try {
			state = directory.state(authorizationHeader);
		}
		catch (RemoteCallException error) {
			throw switch (error.status()) {
				case 401, 403 -> new ApiException(401, "UNAUTHENTICATED", false);
				case 404 -> ApiException.notFound();
				default -> ApiException.dependency();
			};
		}
		int derived;
		try {
			derived = Tiers.rankFor(new BigInteger(state.standing()));
		}
		catch (RuntimeException error) {
			throw ApiException.dependency();
		}
		if (derived != state.rank()) {
			// Player's Rank must be the derivation of its committed Standing; disagreement is technical.
			throw ApiException.dependency();
		}
		var known = bindings.find(issuer, subject);
		if (known.isPresent() && !known.get().equals(state.playerId())) {
			throw new ApiException(409, "KEY_CONFLICT", false);
		}
		if (known.isEmpty()) {
			bindings.record(issuer, subject, state.playerId());
		}
		return new PlayerContext(state.playerId(), issuer, subject, derived, state.standing());
	}

}
