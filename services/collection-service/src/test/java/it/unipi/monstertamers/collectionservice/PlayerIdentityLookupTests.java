package it.unipi.monstertamers.collectionservice;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.client.RestClient;

import it.unipi.monstertamers.collectionservice.api.ApiErrorWriter;
import it.unipi.monstertamers.collectionservice.api.ApiExceptionHandler;
import it.unipi.monstertamers.collectionservice.collection.PersonalCollectionController;
import it.unipi.monstertamers.collectionservice.collection.PersonalCollectionDtos;
import it.unipi.monstertamers.collectionservice.collection.PersonalCollectionService;
import it.unipi.monstertamers.collectionservice.collection.TeamController;
import it.unipi.monstertamers.collectionservice.collection.TeamService;
import it.unipi.monstertamers.collectionservice.security.PlayerProfileIdentityResolver;
import it.unipi.monstertamers.collectionservice.security.SecurityConfiguration;

@WebMvcTest(controllers = {PersonalCollectionController.class, TeamController.class}, properties = {
		"spring.security.oauth2.resourceserver.jwt.issuer-uri=https://identity.example.test/realm",
		"spring.security.oauth2.resourceserver.jwt.jwk-set-uri=https://identity.example.test/jwks",
		"spring.security.oauth2.resourceserver.jwt.audiences=collection-test"})
@ImportAutoConfiguration(ServletWebSecurityAutoConfiguration.class)
@Import({SecurityConfiguration.class, ApiExceptionHandler.class, ApiErrorWriter.class,
		PlayerProfileIdentityResolver.class, PlayerIdentityLookupTests.PlayerClientFixture.class})
class PlayerIdentityLookupTests {
	private static final String PLAYER_STATE = "https://player-service:8443/api/v1/players/me/state";
	private static final String BROWSER_TOKEN = "fixture-browser-token";

	@Autowired MockMvc mvc;
	@Autowired MockRestServiceServer player;
	@MockitoBean PersonalCollectionService collection;
	@MockitoBean TeamService teams;

	@BeforeEach
	void resetPlayerExpectations() {
		player.reset();
	}

	@AfterEach
	void verifyPlayerExpectations() {
		player.verify();
	}

	@ParameterizedTest
	@CsvSource({"/api/v1/collection", "/api/v1/teams"})
	void unprovisionedIdentityOnlyTriggersAStateRead(String path) throws Exception {
		stateRead().andRespond(withStatus(HttpStatus.NOT_FOUND));

		mvc.perform(get(path).with(browserToken()))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"))
				.andExpect(jsonPath("$.retryable").value(false));
		verifyNoInteractions(collection, teams);
	}

	@Test
	void usesTheUuidReturnedByPlayerState() throws Exception {
		UUID playerId = UUID.fromString("30000000-0000-4000-8000-000000000001");
		stateRead().andRespond(withSuccess("""
				{"playerId":"%s","charter":null,"standing":"0","rank":1,"onboardingStatus":"NOT_STARTED"}
				""".formatted(playerId), MediaType.APPLICATION_JSON));
		when(collection.list(playerId)).thenReturn(new PersonalCollectionDtos.CollectionView(List.of()));

		mvc.perform(get("/api/v1/collection").with(browserToken()))
				.andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
		verify(collection).list(playerId);
	}

	@ParameterizedTest
	@CsvSource({"401,401,UNAUTHENTICATED", "403,403,FORBIDDEN", "500,503,DEPENDENCY_UNAVAILABLE"})
	void preservesPlayerAuthenticationAndOutageHandling(int upstream, int expected, String code) throws Exception {
		stateRead().andRespond(withStatus(HttpStatus.valueOf(upstream)));

		mvc.perform(get("/api/v1/collection").with(browserToken()))
				.andExpect(status().is(expected)).andExpect(jsonPath("$.code").value(code));
		verifyNoInteractions(collection, teams);
	}

	@Test
	void transportFailureIsRetryable() throws Exception {
		stateRead().andRespond(withException(new IOException("Player unavailable")));

		mvc.perform(get("/api/v1/collection").with(browserToken()))
				.andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.retryable").value(true));
		verifyNoInteractions(collection, teams);
	}

	@Test
	void unauthenticatedRequestDoesNotContactPlayer() throws Exception {
		mvc.perform(get("/api/v1/collection")).andExpect(status().isUnauthorized());
		verifyNoInteractions(collection, teams);
	}

	private org.springframework.test.web.client.ResponseActions stateRead() {
		return player.expect(requestTo(PLAYER_STATE)).andExpect(method(HttpMethod.GET))
				.andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + BROWSER_TOKEN));
	}

	private static org.springframework.test.web.servlet.request.RequestPostProcessor browserToken() {
		return jwt().jwt(token -> token.tokenValue(BROWSER_TOKEN).subject("browser-identity")
				.audience(List.of("collection-test", "player-test")));
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class PlayerClientFixture {
		@Bean
		RestClient.Builder playerClientBuilder() {
			return RestClient.builder();
		}

		@Bean
		MockRestServiceServer mockPlayer(RestClient.Builder builder) {
			return MockRestServiceServer.bindTo(builder).build();
		}

		@Bean
		RestClient playerRestClient(RestClient.Builder builder, MockRestServiceServer mockPlayer) {
			return builder.build();
		}
	}
}
