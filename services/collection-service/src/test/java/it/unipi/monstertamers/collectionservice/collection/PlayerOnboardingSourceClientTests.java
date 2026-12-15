package it.unipi.monstertamers.collectionservice.collection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

import java.net.URI;
import java.util.UUID;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

class PlayerOnboardingSourceClientTests {
	private static final URI PLAYER = URI.create("https://player.test/internal/v1/players/");
	private static final URI TOKEN = URI.create("https://identity.test/token");
	private final UUID playerId = UUID.randomUUID();
	private final RestClient.Builder builder = RestClient.builder();
	private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

	@ParameterizedTest
	@CsvSource({"401,403", "403,403", "404,403", "500,503", "204,503"})
	void distinguishesPlayerDenialsFromUnavailableOnboarding(int upstream, int expected) {
		server.expect(requestTo("https://identity.test/token")).andExpect(method(HttpMethod.POST))
				.andRespond(withSuccess("{\"access_token\":\"service-token\"}", MediaType.APPLICATION_JSON));
		server.expect(requestTo(PLAYER + playerId.toString() + "/onboarding")).andExpect(method(HttpMethod.GET))
				.andExpect(header("Authorization", "Bearer service-token"))
				.andRespond(withStatus(HttpStatus.valueOf(upstream)));
		assertStatus("collection-client", "secret", expected);
	}

	@ParameterizedTest
	@CsvSource({"200,'{}'", "200,'{\"access_token\":\" \"}'", "204,''", "503,''"})
	void unusableTokenResponsePreventsPlayerLookup(int status, String body) {
		server.expect(requestTo(TOKEN)).andRespond(withStatus(HttpStatus.valueOf(status))
				.contentType(MediaType.APPLICATION_JSON).body(body));
		assertStatus("collection-client", "secret", 503);
	}

	@ParameterizedTest
	@CsvSource({"'',secret", "collection-client,''"})
	void missingCredentialsPreventAnyNetworkCalls(String clientId, String secret) {
		assertStatus(clientId, secret, 503);
	}

	@ParameterizedTest
	@ValueSource(strings = {"http://player.test", "https://user@player.test"})
	void rejectsInsecureOrCredentialedUris(URI uri) {
		assertThatThrownBy(() -> new PlayerOnboardingSourceClient(uri, TOKEN, "client", "secret", builder.build()))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new PlayerOnboardingSourceClient(PLAYER, uri, "client", "secret", builder.build()))
				.isInstanceOf(IllegalArgumentException.class);
	}

	private void assertStatus(String clientId, String secret, int expected) {
		var client = new PlayerOnboardingSourceClient(PLAYER, TOKEN, clientId, secret, builder.build());
		assertThatThrownBy(() -> client.read(playerId))
				.isInstanceOfSatisfying(ResponseStatusException.class,
						exception -> assertThat(exception.getStatusCode().value()).isEqualTo(expected));
		server.verify();
	}
}
