package it.unipi.monstertamers.collectionservice;

import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import it.unipi.monstertamers.collectionservice.api.ApiErrorWriter;
import it.unipi.monstertamers.collectionservice.api.ApiExceptionHandler;
import it.unipi.monstertamers.collectionservice.collection.StarterGrantController;
import it.unipi.monstertamers.collectionservice.collection.StarterGrantDtos;
import it.unipi.monstertamers.collectionservice.collection.StarterGrantService;
import it.unipi.monstertamers.collectionservice.security.SecurityConfiguration;

@WebMvcTest(value = StarterGrantController.class, properties = {
		"spring.security.oauth2.resourceserver.jwt.issuer-uri=https://identity.example.test/realm",
		"spring.security.oauth2.resourceserver.jwt.jwk-set-uri=https://identity.example.test/jwks",
		"spring.security.oauth2.resourceserver.jwt.audiences=collection-test",
		"collection.security.internal-audience=service-internal",
		"collection.security.starter-enabled=true",
		"collection.security.jwks-certificate-sha256=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
		"collection.security.starter-caller-azp=player-service",
		"collection.security.starter-caller-sub=service-account-player-service"})
@ImportAutoConfiguration(ServletWebSecurityAutoConfiguration.class)
@Import({SecurityConfiguration.class, ApiExceptionHandler.class, ApiErrorWriter.class})
class StarterGrantControllerTests {
	private static final UUID PLAYER_ID = UUID.fromString("30000000-0000-4000-8000-000000000001");
	private static final UUID GRANT_ID = UUID.fromString("50000000-0000-4000-8000-000000000001");
	private static final StarterGrantDtos.StarterRequest REQUEST = new StarterGrantDtos.StarterRequest(GRANT_ID,
			"v1.0", "74b5c2155886f520e9dd24b5ae1dba9681386d521d46425f961a0ebfc5d7c586");
	private static final StarterGrantDtos.Receipt RECEIPT = new StarterGrantDtos.Receipt(
			UUID.fromString("50000000-0000-4000-8000-000000000002"), PLAYER_ID, GRANT_ID, "v1.0",
			REQUEST.starterPolicyDigest(), List.of(new StarterGrantDtos.Starter("Mossgrum", 1),
					new StarterGrantDtos.Starter("Quillwick", 1), new StarterGrantDtos.Starter("Glimmoth", 1)),
			"60000000-0000-4000-8000-000000000001", OffsetDateTime.parse("2026-11-14T00:00:00Z"));

	@Autowired MockMvc mockMvc;
	@MockitoBean StarterGrantService grants;

	@Test
	void verifiedPlayerServiceCanGrantOverSecureInternalRoute() throws Exception {
		when(grants.grant(PLAYER_ID, REQUEST)).thenReturn(new StarterGrantService.GrantResult(RECEIPT, true));
		mockMvc.perform(put("/internal/v1/players/" + PLAYER_ID + "/starter-grant").secure(true)
					.with(authorizedPlayerService()).contentType(MediaType.APPLICATION_JSON).content(requestJson()))
				.andExpect(status().isCreated()).andExpect(jsonPath("$.playerId").value(PLAYER_ID.toString()))
				.andExpect(jsonPath("$.starters.length()").value(3)).andExpect(jsonPath("$.starters[0].initialBond").value(1));
	}

	@Test
	void invalidInputAndUntrustedCallersCannotGrantStarters() throws Exception {
		mockMvc.perform(put("/internal/v1/players/" + PLAYER_ID + "/starter-grant").secure(true)
					.with(authorizedPlayerService()).contentType(MediaType.APPLICATION_JSON)
					.content(requestJson().replace("}", ",\"species\":\"Cheater\"}")))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		mockMvc.perform(put("/internal/v1/players/" + PLAYER_ID + "/starter-grant").secure(true)
					.with(jwt()).contentType(MediaType.APPLICATION_JSON).content(requestJson()))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
		mockMvc.perform(put("/internal/v1/players/" + PLAYER_ID + "/starter-grant").secure(true)
					.with(jwt().jwt(token -> token.subject("service-account-player-service")
							.claim("azp", "player-service").claim("scope", "collection:starter-grant:write player:profile:read")
							.audience(List.of("collection-test", "service-internal")))
						.authorities(new SimpleGrantedAuthority("SCOPE_collection:starter-grant:write")))
					.contentType(MediaType.APPLICATION_JSON).content(requestJson()))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
		mockMvc.perform(put("/internal/v1/players/" + PLAYER_ID + "/starter-grant")
					.with(authorizedPlayerService()).contentType(MediaType.APPLICATION_JSON).content(requestJson()))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
		mockMvc.perform(put("/internal/v1/players/" + PLAYER_ID + "/starter-grant").secure(true)
					.with(serviceToken("wrong-client", "service-account-player-service", List.of("collection-test", "service-internal"), "collection:starter-grant:write"))
					.contentType(MediaType.APPLICATION_JSON).content(requestJson()))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
		mockMvc.perform(put("/internal/v1/players/" + PLAYER_ID + "/starter-grant").secure(true)
					.with(serviceToken("player-service", "wrong-service-account", List.of("collection-test", "service-internal"), "collection:starter-grant:write"))
					.contentType(MediaType.APPLICATION_JSON).content(requestJson()))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
		mockMvc.perform(put("/internal/v1/players/" + PLAYER_ID + "/starter-grant").secure(true)
					.with(serviceToken("player-service", "service-account-player-service", List.of("collection-test"), "collection:starter-grant:write"))
					.contentType(MediaType.APPLICATION_JSON).content(requestJson()))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
		mockMvc.perform(put("/internal/v1/players/" + PLAYER_ID + "/starter-grant")
					.contentType(MediaType.APPLICATION_JSON).content(requestJson()))
				.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
		verifyNoInteractions(grants);
	}

	@Test
	void replayReturnsOriginalReceiptAsOk() throws Exception {
		when(grants.grant(PLAYER_ID, REQUEST)).thenReturn(new StarterGrantService.GrantResult(RECEIPT, false));
		mockMvc.perform(put("/internal/v1/players/" + PLAYER_ID + "/starter-grant").secure(true)
					.with(authorizedPlayerService()).contentType(MediaType.APPLICATION_JSON).content(requestJson()))
				.andExpect(status().isOk()).andExpect(jsonPath("$.receiptId").value(RECEIPT.receiptId().toString()));
	}

	private static org.springframework.test.web.servlet.request.RequestPostProcessor authorizedPlayerService() {
		return serviceToken("player-service", "service-account-player-service", List.of("collection-test", "service-internal"),
				"collection:starter-grant:write");
	}

	private static org.springframework.test.web.servlet.request.RequestPostProcessor serviceToken(String azp, String subject,
			List<String> audiences, String scope) {
		return jwt().jwt(token -> token.subject(subject).claim("azp", azp).claim("scope", scope).audience(audiences))
				.authorities(new SimpleGrantedAuthority("SCOPE_collection:starter-grant:write"));
	}

	private static String requestJson() {
		return "{\"grantId\":\"" + GRANT_ID + "\",\"rulesVersion\":\"v1.0\",\"starterPolicyDigest\":\""
				+ REQUEST.starterPolicyDigest() + "\"}";
	}
}
