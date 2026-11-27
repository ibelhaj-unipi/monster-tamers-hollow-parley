package it.unipi.monstertamers.collectionservice.collection;

import java.net.URI;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

import static org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE;

/** Retrieves Player's authenticated onboarding source using the configured Collection service client. */
@Component
public class PlayerOnboardingSourceClient implements OnboardingSourceClient {
	private final RestClient client;
	private final URI onboardingBaseUri;
	private final URI tokenUri;
	private final String clientId;
	private final String clientSecret;

	public PlayerOnboardingSourceClient(
			@Value("${collection.player.onboarding-uri}") URI onboardingBaseUri,
			@Value("${collection.player.token-uri}") URI tokenUri,
			@Value("${collection.player.client-id}") String clientId,
			@Value("${collection.player.client-secret}") String clientSecret) {
		this(onboardingBaseUri, tokenUri, clientId, clientSecret, RestClient.create());
	}

	PlayerOnboardingSourceClient(URI onboardingBaseUri, URI tokenUri, String clientId, String clientSecret,
			RestClient client) {
		this.onboardingBaseUri = requireHttps(onboardingBaseUri);
		this.tokenUri = requireHttps(tokenUri);
		this.clientId = clientId;
		this.clientSecret = clientSecret;
		this.client = client;
	}

	@Override
	public OnboardingSource read(UUID playerId) {
		if (clientId.isBlank() || clientSecret.isBlank()) {
			throw new ResponseStatusException(SERVICE_UNAVAILABLE, "Player onboarding source is unavailable");
		}
		String accessToken;
		try {
			accessToken = accessToken();
		}
		catch (RestClientException exception) {
			throw new ResponseStatusException(SERVICE_UNAVAILABLE, "Player onboarding source is unavailable");
		}
		try {
			URI uri = URI.create(onboardingBaseUri.toString().replaceAll("/+$", "") + "/" + playerId + "/onboarding");
			OnboardingSource source = client.get().uri(uri)
					.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
					.retrieve().body(OnboardingSource.class);
			if (source == null) throw new ResponseStatusException(SERVICE_UNAVAILABLE);
			return source;
		}
		catch (RestClientResponseException exception) {
			if (exception.getStatusCode().value() == 404) {
				throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Player onboarding source does not authorize this grant");
			}
			if (exception.getStatusCode().value() == 401 || exception.getStatusCode().value() == 403) {
				throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Player onboarding source is not available");
			}
			throw new ResponseStatusException(SERVICE_UNAVAILABLE, "Player onboarding source is unavailable");
		}
		catch (RestClientException exception) {
			throw new ResponseStatusException(SERVICE_UNAVAILABLE, "Player onboarding source is unavailable");
		}
	}

	private String accessToken() {
		MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
		form.add("grant_type", "client_credentials");
		form.add("scope", "player:onboarding:read");
		TokenResponse response = client.post().uri(tokenUri)
				.contentType(MediaType.APPLICATION_FORM_URLENCODED)
				.headers(headers -> headers.setBasicAuth(clientId, clientSecret))
				.body(form).retrieve().body(TokenResponse.class);
		if (response == null || response.accessToken() == null || response.accessToken().isBlank()) {
			throw new ResponseStatusException(SERVICE_UNAVAILABLE, "Player onboarding source is unavailable");
		}
		return response.accessToken();
	}

	private static URI requireHttps(URI uri) {
		if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getUserInfo() != null) {
			throw new IllegalArgumentException("Player service and token URIs must use HTTPS and contain no credentials");
		}
		return uri;
	}

	private record TokenResponse(String access_token) {
		String accessToken() { return access_token; }
	}
}
