package it.unipi.monstertamers.collectionservice.security;

import java.net.URI;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

import static org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE;

/** Resolves an existing Player through the read-only state endpoint using the validated user token. */
@Component
public class PlayerProfileIdentityResolver implements PlayerIdentityResolver {
	private final RestClient playerClient;
	private final URI profileUri;

	@Autowired
	public PlayerProfileIdentityResolver(
			@Value("${collection.player.profile-uri}") URI profileUri, RestClient playerRestClient) {
		if (!"https".equalsIgnoreCase(profileUri.getScheme()) || profileUri.getUserInfo() != null) {
			throw new IllegalArgumentException("Player profile URI must use HTTPS and contain no credentials");
		}
		this.profileUri = profileUri;
		this.playerClient = playerRestClient;
	}

	@Override
	public UUID resolve(Jwt caller) {
		try {
			PlayerIdentity profile = playerClient.get().uri(profileUri)
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + caller.getTokenValue())
					.retrieve().body(PlayerIdentity.class);
			if (profile == null || profile.playerId() == null) {
				throw new ResponseStatusException(SERVICE_UNAVAILABLE, "Player identity is unavailable");
			}
			return profile.playerId();
		}
		catch (RestClientResponseException exception) {
			if (exception.getStatusCode().value() == 401) {
				throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Player identity is unavailable");
			}
			if (exception.getStatusCode().value() == 403) {
				throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Player identity is unavailable");
			}
			if (exception.getStatusCode().value() == 404) {
				throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Player identity does not exist");
			}
			throw new ResponseStatusException(SERVICE_UNAVAILABLE, "Player identity is unavailable");
		}
		catch (RestClientException exception) {
			throw new ResponseStatusException(SERVICE_UNAVAILABLE, "Player identity is unavailable");
		}
	}

	private record PlayerIdentity(UUID playerId) { }
}
