package it.unipi.monstertamers.collectionservice.collection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

import java.net.URI;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

class PlayerOnboardingSourceClientTests {
	@Test
	void missingAuthoritativePlayerContextIsForbidden() {
		RestClient.Builder builder = RestClient.builder();
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
		server.expect(requestTo("https://identity.test/token")).andExpect(method(HttpMethod.POST))
				.andRespond(withSuccess("{\"access_token\":\"service-token\"}", MediaType.APPLICATION_JSON));
		server.expect(requestTo("https://player.test/internal/v1/players/30000000-0000-4000-8000-000000000001/onboarding"))
				.andExpect(method(HttpMethod.GET)).andRespond(withStatus(HttpStatus.NOT_FOUND));
		var client = new PlayerOnboardingSourceClient(URI.create("https://player.test/internal/v1/players"),
				URI.create("https://identity.test/token"), "collection-client", "secret", builder.build());

		assertThatThrownBy(() -> client.read(UUID.fromString("30000000-0000-4000-8000-000000000001")))
				.isInstanceOfSatisfying(ResponseStatusException.class,
						exception -> assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
		server.verify();
	}
}
