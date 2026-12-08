package it.unipi.monstertamers.playerservice;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

import com.sun.net.httpserver.HttpServer;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import it.unipi.monstertamers.playerservice.onboarding.PlayerSnapshotController;
import it.unipi.monstertamers.playerservice.onboarding.PlayerSnapshots;
import it.unipi.monstertamers.playerservice.player.domain.Charter;
import it.unipi.monstertamers.playerservice.player.api.PlayerProfileController;
import it.unipi.monstertamers.playerservice.player.application.PlayerProfileService;
import it.unipi.monstertamers.playerservice.player.domain.Player;
import it.unipi.monstertamers.playerservice.player.persistence.PlayerRepository;
import it.unipi.monstertamers.playerservice.security.SecurityConfiguration;

@WebMvcTest({PlayerProfileController.class, it.unipi.monstertamers.playerservice.player.api.PlayerStateController.class, PlayerSnapshotController.class})
@ImportAutoConfiguration(ServletWebSecurityAutoConfiguration.class)
@Import({PlayerProfileService.class, SecurityConfiguration.class})
class PlayerProfileControllerTests {

	private static final String ISSUER = "https://identity.example.test/realm";
	private static final String AUDIENCE = "player-service-test";
	private static final String SUBJECT = "subject-123";
	private static final UUID PLAYER_ID = UUID.fromString("fbdc7a6a-cb89-4867-9e97-37050087c3d5");
	private static final KeyPair TRUSTED_KEY = generateKeyPair();
	private static final KeyPair UNTRUSTED_KEY = generateKeyPair();
	private static HttpServer jwkServer;

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private it.unipi.monstertamers.playerservice.player.persistence.PlayerStateRepository states;

	@MockitoBean
	private it.unipi.monstertamers.playerservice.player.application.PlayerStateService stateService;

	@MockitoBean
	private PlayerRepository playerRepository;

	@MockitoBean
	private PlayerSnapshots snapshots;

	@DynamicPropertySource
	static void configureOidc(DynamicPropertyRegistry registry) {
		registry.add("PLAYER_OIDC_ISSUER", () -> ISSUER);
		registry.add("PLAYER_OIDC_AUDIENCE", () -> AUDIENCE);
		registry.add("PLAYER_OIDC_JWK_SET_URI", PlayerProfileControllerTests::startJwkServer);
        registry.add("player.rewards.internal-audience", () -> "player-internal");
        registry.add("player.rewards.encounter-client-id", () -> "encounter-service");
        registry.add("player.rewards.encounter-subject", () -> "encounter-account");
	}

    @Test
    void signedEncounterTokenCanFreezeAndReplayOnlyItsBoundPlayer() throws Exception {
        UUID encounter = UUID.randomUUID();
        var request = new PlayerSnapshots.Request(encounter, PLAYER_ID, 1, "v1.0");
        var snapshot = new PlayerSnapshots.Snapshot(UUID.randomUUID(), encounter, PLAYER_ID, 1, Charter.DROVER,
                "1", "0", 1, UUID.randomUUID().toString(), "0", "v1.0");
        String key = "player-snapshot:" + encounter;
        when(snapshots.freeze(request, key)).thenReturn(
                new PlayerSnapshots.Result(snapshot, true), new PlayerSnapshots.Result(snapshot, false));
        String body = """
                {"encounterId":"%s","playerId":"%s","tier":1,"rulesVersion":"v1.0"}
                """.formatted(encounter, PLAYER_ID);
        var endpoint = "/internal/v1/player-snapshots";
        var token = snapshotToken(PLAYER_ID, "player:snapshot:write");
        for (String invalid : java.util.List.of(snapshotToken(UUID.randomUUID(), "player:snapshot:write"),
                snapshotToken(PLAYER_ID, "player:standing:write"))) {
            mockMvc.perform(post(endpoint).secure(true).header("Authorization", invalid).header("Idempotency-Key", key)
                    .contentType("application/json").content(body)).andExpect(status().isForbidden());
        }
        var first = mockMvc.perform(post(endpoint).secure(true).header("Authorization", token)
                .header("Idempotency-Key", key).contentType("application/json").content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.snapshotId").value(snapshot.snapshotId().toString()))
                .andReturn();
        var retry = mockMvc.perform(post(endpoint).secure(true).header("Authorization", token)
                .header("Idempotency-Key", key).contentType("application/json").content(body))
                .andExpect(status().isOk()).andReturn();
        org.assertj.core.api.Assertions.assertThat(retry.getResponse().getContentAsString())
                .isEqualTo(first.getResponse().getContentAsString());
    }

    private static String snapshotToken(UUID player, String scope) throws JOSEException {
        var now = Instant.now();
        var claims = new JWTClaimsSet.Builder().issuer(ISSUER).subject("encounter-account")
                .audience(java.util.List.of(AUDIENCE, "player-internal")).issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(300))).claim("azp", "encounter-service")
                .claim("player_id", player.toString()).claim("scope", scope).build();
        var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test-key").build(), claims);
        jwt.sign(new RSASSASigner((RSAPrivateKey) TRUSTED_KEY.getPrivate()));
        return "Bearer " + jwt.serialize();
    }

	@BeforeEach
	void configureRepository() {
		when(playerRepository.createOrGet(ISSUER, SUBJECT, null)).thenReturn(new Player(
				PLAYER_ID, ISSUER, SUBJECT, null, null, null));
	}

	@AfterAll
	static void stopJwkServer() {
		if (jwkServer != null) {
			jwkServer.stop(0);
		}
	}

	@Test
	void provisionsFromValidatedClaimsAndIgnoresIdentityInRequestBody() throws Exception {
		mockMvc.perform(post("/api/v1/players/me")
					.header("Authorization", bearerToken(ISSUER, AUDIENCE, TRUSTED_KEY))
					.contentType("application/json")
					.content("{\"oidcIssuer\":\"https://attacker.example\",\"oidcSubject\":\"forged\"}"))
				.andExpect(status().isCreated())
				.andExpect(header().string("Location", "/api/v1/players/me"))
				.andExpect(jsonPath("$.playerId").value(PLAYER_ID.toString()))
				.andExpect(jsonPath("$.displayName").value(org.hamcrest.Matchers.nullValue()))
				.andExpect(jsonPath("$.oidcIssuer").doesNotExist())
				.andExpect(jsonPath("$.oidcSubject").doesNotExist());

		verify(playerRepository).createOrGet(ISSUER, SUBJECT, null);
	}

	@Test
	void repeatedProvisioningReturnsTheSameProfile() throws Exception {
		String token = bearerToken(ISSUER, AUDIENCE, TRUSTED_KEY);

		String firstResponse = mockMvc.perform(post("/api/v1/players/me").header("Authorization", token))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		String repeatedResponse = mockMvc.perform(post("/api/v1/players/me").header("Authorization", token))
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();

		org.assertj.core.api.Assertions.assertThat(repeatedResponse).isEqualTo(firstResponse);
		org.mockito.Mockito.verify(playerRepository, org.mockito.Mockito.times(2))
				.createOrGet(ISSUER, SUBJECT, null);
	}

	@Test
	void rejectsMissingAndMalformedAuthorization() throws Exception {
		mockMvc.perform(post("/api/v1/players/me"))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(post("/api/v1/players/me").header("Authorization", "Bearer not-a-jwt"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void rejectsTokenWithWrongIssuer() throws Exception {
		mockMvc.perform(post("/api/v1/players/me")
					.header("Authorization", bearerToken("https://wrong.example", AUDIENCE, TRUSTED_KEY)))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void rejectsTokenWithWrongAudience() throws Exception {
		mockMvc.perform(post("/api/v1/players/me")
					.header("Authorization", bearerToken(ISSUER, "another-service", TRUSTED_KEY)))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void rejectsExpiredToken() throws Exception {
		Instant expiredAt = Instant.now().minusSeconds(300);
		mockMvc.perform(post("/api/v1/players/me")
					.header("Authorization", bearerToken(ISSUER, AUDIENCE, TRUSTED_KEY,
							expiredAt.minusSeconds(300), expiredAt)))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void rejectsTokenWithFutureNotBeforeClaim() throws Exception {
		Instant now = Instant.now();
		mockMvc.perform(post("/api/v1/players/me")
					.header("Authorization", bearerToken(ISSUER, AUDIENCE, TRUSTED_KEY,
							now, now.plusSeconds(600), now.plusSeconds(300))))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void rejectsTokenWithInvalidSignature() throws Exception {
		mockMvc.perform(post("/api/v1/players/me")
					.header("Authorization", bearerToken(ISSUER, AUDIENCE, UNTRUSTED_KEY)))
				.andExpect(status().isUnauthorized());
	}

    @Test
    void timestampPolicyProtectsPublicProvisioningBeforePersistence() throws Exception {
        var now = Instant.now();
        for (Instant[] timestamps : new Instant[][]{
                {null, now.plusSeconds(300)}, {now, null},
                {now.minusSeconds(120), now.minusSeconds(45)}, {now.plusSeconds(120), now.plusSeconds(300)}}) {
            mockMvc.perform(post("/api/v1/players/me").header("Authorization",
                    bearerToken(ISSUER, AUDIENCE, TRUSTED_KEY, timestamps[0], timestamps[1])))
                    .andExpect(status().isUnauthorized());
        }
        org.mockito.Mockito.verifyNoInteractions(playerRepository, states, stateService);
    }

    @Test
    void validatesCharterShapeAndNeverAcceptsClientStanding() throws Exception {
        String token = bearerToken(ISSUER, AUDIENCE, TRUSTED_KEY);
        for (String body : java.util.List.of("{}", "{\"charter\":null}", "{\"charter\":12}", "{\"charter\":\"OTHER\"}", "{\"charter\":\"DROVER\",\"standing\":100}")) {
            mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/players/me/charter")
                .header("Authorization", token).contentType("application/json").content(body)).andExpect(status().isBadRequest());
        }
        org.mockito.Mockito.verifyNoInteractions(stateService);
    }

    @Test
    void readsAndSelectsOnlyValidatedIdentityState() throws Exception {
        var state = new it.unipi.monstertamers.playerservice.player.api.PlayerStateResponse(PLAYER_ID,
            it.unipi.monstertamers.playerservice.player.domain.Charter.DROVER, "0", 1);
        when(stateService.read(ISSUER, SUBJECT)).thenReturn(state);
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/players/me/state")
            .header("Authorization", bearerToken(ISSUER, AUDIENCE, TRUSTED_KEY)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.standing").value("0")).andExpect(jsonPath("$.rank").value(1));
        when(stateService.select(ISSUER, SUBJECT, it.unipi.monstertamers.playerservice.player.domain.Charter.DROVER))
            .thenReturn(new it.unipi.monstertamers.playerservice.player.application.PlayerStateService.Selection(true, state))
            .thenReturn(new it.unipi.monstertamers.playerservice.player.application.PlayerStateService.Selection(false, state));
        for (int expected : new int[]{201, 200}) {
            mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/players/me/charter")
                .header("Authorization", bearerToken(ISSUER, AUDIENCE, TRUSTED_KEY)).contentType("application/json").content("{\"charter\":\"DROVER\"}"))
                .andExpect(status().is(expected));
        }
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/players/me/state")).andExpect(status().isUnauthorized());
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/players/me/charter").contentType("application/json").content("{\"charter\":\"DROVER\"}")).andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsMissingAndBlankSubjectsBeforePersistence() throws Exception {
        for (String subject : new String[]{null, "", " ", "\t\n"}) {
            var now = Instant.now();
            var claims = new JWTClaimsSet.Builder().issuer(ISSUER).subject(subject).audience(AUDIENCE)
                .issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(300))).build();
            var token = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test-key").build(), claims);
            token.sign(new RSASSASigner((RSAPrivateKey) TRUSTED_KEY.getPrivate()));
            mockMvc.perform(post("/api/v1/players/me").header("Authorization", "Bearer " + token.serialize())).andExpect(status().isUnauthorized());
        }
        org.mockito.Mockito.verifyNoInteractions(playerRepository, states, stateService);
    }

	private static String startJwkServer() {
		if (jwkServer == null) {
			try {
				jwkServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
				String jwkSet = new JWKSet(new RSAKey.Builder((RSAPublicKey) TRUSTED_KEY.getPublic())
						.keyID("test-key").build().toPublicJWK()).toString();
				jwkServer.createContext("/jwks", exchange -> {
					byte[] response = jwkSet.getBytes(StandardCharsets.UTF_8);
					exchange.getResponseHeaders().set("Content-Type", "application/json");
					exchange.sendResponseHeaders(200, response.length);
					try (var output = exchange.getResponseBody()) {
						output.write(response);
					}
				});
				jwkServer.start();
			} catch (IOException exception) {
				throw new IllegalStateException("Could not start local JWK test server", exception);
			}
		}
		return "http://127.0.0.1:" + jwkServer.getAddress().getPort() + "/jwks";
	}

	private static String bearerToken(String issuer, String audience, KeyPair keyPair) {
		Instant now = Instant.now();
		return bearerToken(issuer, audience, keyPair, now, now.plusSeconds(300));
	}

	private static String bearerToken(String issuer, String audience, KeyPair keyPair,
			Instant issuedAt, Instant expiresAt) {
		return bearerToken(issuer, audience, keyPair, issuedAt, expiresAt, null);
	}

	private static String bearerToken(String issuer, String audience, KeyPair keyPair,
			Instant issuedAt, Instant expiresAt, Instant notBefore) {
		JWTClaimsSet.Builder claimsBuilder = new JWTClaimsSet.Builder()
				.issuer(issuer)
				.subject(SUBJECT)
				.audience(audience);
		if (issuedAt != null) claimsBuilder.issueTime(Date.from(issuedAt));
		if (expiresAt != null) claimsBuilder.expirationTime(Date.from(expiresAt));
		if (notBefore != null) {
			claimsBuilder.notBeforeTime(Date.from(notBefore));
		}
		JWTClaimsSet claims = claimsBuilder.build();
		SignedJWT signedJwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256)
				.type(JOSEObjectType.JWT).keyID("test-key").build(), claims);
		try {
			signedJwt.sign(new RSASSASigner((RSAPrivateKey) keyPair.getPrivate()));
		} catch (JOSEException exception) {
			throw new IllegalStateException("Could not sign local test token", exception);
		}
		return "Bearer " + signedJwt.serialize();
	}

	private static KeyPair generateKeyPair() {
		try {
			KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
			generator.initialize(2048);
			return generator.generateKeyPair();
		} catch (java.security.GeneralSecurityException exception) {
			throw new IllegalStateException("Could not generate local test key", exception);
		}
	}
}