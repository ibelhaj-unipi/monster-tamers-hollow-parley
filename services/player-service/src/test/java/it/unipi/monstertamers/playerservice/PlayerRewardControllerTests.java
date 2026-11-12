package it.unipi.monstertamers.playerservice;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import com.sun.net.httpserver.HttpServer;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import it.unipi.monstertamers.playerservice.reward.*;
import it.unipi.monstertamers.playerservice.security.SecurityConfiguration;
import tools.jackson.databind.ObjectMapper;

@WebMvcTest(RewardController.class)
@ImportAutoConfiguration(ServletWebSecurityAutoConfiguration.class)
@Import({SecurityConfiguration.class, RewardErrorHandler.class})
class PlayerRewardControllerTests {
    private static final String ISSUER = "https://reward-identity.example.test";
    private static final UUID PLAYER = UUID.randomUUID();
    private static final UUID ENCOUNTER = UUID.randomUUID();
    private static final RSAKey KEY = key();
    private static HttpServer jwks;
    @Autowired MockMvc mvc;
    @MockitoBean RewardSettlementService service;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry p) {
        p.add("PLAYER_OIDC_ISSUER", () -> ISSUER); p.add("PLAYER_OIDC_AUDIENCE", () -> "player-test");
        p.add("PLAYER_OIDC_JWK_SET_URI", PlayerRewardControllerTests::jwks);
        p.add("player.rewards.internal-audience", () -> "player-internal");
        p.add("player.rewards.encounter-client-id", () -> "encounter-service");
        p.add("player.rewards.encounter-subject", () -> "encounter-subject");
    }
    @AfterAll static void stop() { if (jwks != null) jwks.stop(0); }

    @Test
    void acceptsSignedBoundServiceCommandAndExactReplay() throws Exception {
        var receipt = receipt(PLAYER);
        when(service.apply(any())).thenReturn(new StandingReceiptRepository.SettlementResult(true, receipt),
                new StandingReceiptRepository.SettlementResult(false, receipt));
        for (int code : new int[]{201, 200}) mvc.perform(put(path()).secure(true).header("Authorization", token(Map.of()))
                .contentType("application/json").content(command())).andExpect(status().is(code))
                .andExpect(jsonPath("$.standingAfter").value("10")).andExpect(jsonPath("$.bonusStanding").value("0"));
    }

    @Test
    void ordinaryPlayerMissingAndMalformedTokensCannotSettle() throws Exception {
        mvc.perform(put(path()).secure(true).contentType("application/json").content(command())).andExpect(status().isUnauthorized());
        mvc.perform(put(path()).secure(true).header("Authorization", "Bearer malformed").contentType("application/json").content(command())).andExpect(status().isUnauthorized());
        mvc.perform(put(path()).secure(true).header("Authorization", token(Map.of("aud", List.of("player-test"), "sub", "ordinary-player")))
                .contentType("application/json").content(command())).andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void rejectsWrongClientSubjectScopeAndActorClaimTypes() throws Exception {
        for (Map<String, Object> claims : List.<Map<String, Object>>of(Map.of("azp", "other-client"), Map.of("azp", 1),
                Map.of("sub", "other-subject"), Map.of("scope", "player:standing:read"), Map.of("scope", List.of("player:standing:write")),
                Map.of("player_id", 3), Map.of("player_id", "not-a-uuid"))) {
            mvc.perform(put(path()).secure(true).header("Authorization", token(claims)).contentType("application/json").content(command()))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(service);
    }

    @Test
    void bothAudiencesIssuerSignatureAndExpiryRemainValidated() throws Exception {
        for (Map<String, Object> claims : List.<Map<String, Object>>of(Map.of("aud", List.of("player-internal")),
                Map.of("iss", ISSUER + "/wrong"), Map.of("exp", Date.from(Instant.now().minusSeconds(300))))) {
            mvc.perform(put(path()).secure(true).header("Authorization", token(claims)).contentType("application/json").content(command()))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(put(path()).secure(true).header("Authorization", token(Map.of("aud", List.of("player-test"))))
                .contentType("application/json").content(command())).andExpect(status().isForbidden());
        var forged = signedToken(Map.of(), key());
        mvc.perform(put(path()).secure(true).header("Authorization", forged).contentType("application/json").content(command())).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    void forwardedHeaderDoesNotAuthorizePlainHttp() throws Exception {
        mvc.perform(put(path()).header("Authorization", token(Map.of())).header("X-Forwarded-Proto", "https")
                .contentType("application/json").content(command())).andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void rejectsDifferentPlayerAndPathBindings() throws Exception {
        mvc.perform(put(path()).secure(true).header("Authorization", token(Map.of("player_id", UUID.randomUUID().toString())))
                .contentType("application/json").content(command())).andExpect(status().isForbidden());
        mvc.perform(put("/internal/v1/encounter-standing/" + UUID.randomUUID()).secure(true).header("Authorization", token(Map.of()))
                .contentType("application/json").content(command())).andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void rejectsUnknownDuplicateAndCoercedJsonFields() throws Exception {
        String c = command();
        for (String body : List.of(c.substring(0,c.length()-1) + ",\"standing\":999}",
                c.substring(0,c.length()-1) + ",\"tier\":2}", c.replace("\"tier\":1", "\"tier\":1.5"),
                c.replace("\"tier\":1", "\"tier\":\"1\""), c.replace("\"resultSeq\":\"1\"", "\"resultSeq\":1"), "null")) {
            mvc.perform(put(path()).secure(true).header("Authorization", token(Map.of())).contentType("application/json").content(body))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(service);
    }

    @Test
    void readsOnlyMatchingOwnerReceiptWithReadScope() throws Exception {
        when(service.find(ENCOUNTER)).thenReturn(receipt(PLAYER));
        mvc.perform(get(path()).secure(true).header("Authorization", token(Map.of("scope", "player:standing:read"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.encounterId").value(ENCOUNTER.toString()));
        mvc.perform(get(path()).secure(true).header("Authorization", token(Map.of("scope", "player:standing:read", "player_id", UUID.randomUUID().toString()))))
                .andExpect(status().isNotFound());
        mvc.perform(get(path()).secure(true).header("Authorization", token(Map.of()))).andExpect(status().isForbidden());
    }

    @Test
    void missingExpirationAndIssuedAtAreRejectedBeforeSettlement() throws Exception {
        for (String field : List.of("exp", "iat")) {
            var claims = new HashMap<String, Object>(); claims.put(field, null);
            mvc.perform(put(path()).secure(true).header("Authorization", token(claims))
                    .contentType("application/json").content(command())).andExpect(status().isUnauthorized());
        }
        verifyNoInteractions(service);
    }

    @Test
    void expirationAndIssuedAtBeyondThirtySecondToleranceAreRejected() throws Exception {
        var now = Instant.now();
        for (Map<String, Object> claims : List.<Map<String, Object>>of(
                Map.of("iat", Date.from(now.minusSeconds(120)), "exp", Date.from(now.minusSeconds(45))),
                Map.of("iat", Date.from(now.plusSeconds(120))),
                Map.of("nbf", Date.from(now.plusSeconds(45))))) {
            mvc.perform(put(path()).secure(true).header("Authorization", token(claims))
                    .contentType("application/json").content(command())).andExpect(status().isUnauthorized());
        }
        verifyNoInteractions(service);
    }

    @Test
    void correctlySignedMalformedTimestampClaimsAreRejected() throws Exception {
        for (String field : List.of("exp", "iat", "nbf")) {
            for (Object malformed : List.of("not-a-timestamp", "1794484800", true, List.of(1), Map.of("seconds", 1))) {
                mvc.perform(put(path()).secure(true).header("Authorization", rawToken(Map.of(field, malformed)))
                        .contentType("application/json").content(command())).andExpect(status().isUnauthorized());
            }
        }
        verifyNoInteractions(service);
    }

    @Test
    void reversedTimestampOrderIsRejected() throws Exception {
        var now = Instant.now();
        mvc.perform(put(path()).secure(true).header("Authorization", token(Map.of(
                "iat", Date.from(now.plusSeconds(20)), "exp", Date.from(now.plusSeconds(10)))))
                .contentType("application/json").content(command())).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    void validServiceTokensWithinToleranceStillSettle() throws Exception {
        when(service.apply(any())).thenReturn(new StandingReceiptRepository.SettlementResult(true, receipt(PLAYER)));
        var now = Instant.now();
        for (Map<String, Object> claims : List.<Map<String, Object>>of(
                Map.of("iat", Date.from(now.minusSeconds(120)), "exp", Date.from(now.minusSeconds(20))),
                Map.of("iat", Date.from(now.plusSeconds(20))),
                Map.of("nbf", Date.from(now.plusSeconds(20))))) {
            mvc.perform(put(path()).secure(true).header("Authorization", token(claims))
                    .contentType("application/json").content(command())).andExpect(status().isCreated());
        }
    }

    @Test
    void receiptReadsApplyTheSameTimestampPolicy() throws Exception {
        var missingExp = new HashMap<String, Object>(); missingExp.put("exp", null);
        missingExp.put("scope", "player:standing:read");
        mvc.perform(get(path()).secure(true).header("Authorization", token(missingExp))).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    private static String rawToken(Map<String, Object> overrides) throws Exception {
        var claims = new HashMap<>(SignedJWT.parse(token(Map.of()).substring(7)).getJWTClaimsSet().toJSONObject());
        claims.putAll(overrides);
        var jwt = new com.nimbusds.jose.JWSObject(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("fixture").build(),
                new com.nimbusds.jose.Payload(claims));
        jwt.sign(new RSASSASigner(KEY));
        return "Bearer " + jwt.serialize();
    }

    private static String path() { return "/internal/v1/encounter-standing/" + ENCOUNTER; }
    private static String command() throws Exception {
        return new ObjectMapper().writeValueAsString(new StandingCommand(PLAYER, ENCOUNTER, "1", "1".repeat(64), "v1", "2".repeat(64),
                "ACCORD", 1, UUID.fromString("11111111-1111-4111-8111-111111111111"), UUID.fromString("22222222-2222-4222-8222-222222222222"), "3".repeat(64)));
    }
    private static StandingReceipt receipt(UUID player) {
        return new StandingReceipt(UUID.randomUUID(), player, ENCOUNTER, "1", "1".repeat(64), UUID.randomUUID(), "3".repeat(64), UUID.randomUUID(),
                "10", "0", "10", "0", "10", 1, UUID.randomUUID(), "2026-11-10T00:00:00Z");
    }
    private static String token(Map<String, Object> overrides) throws Exception { return signedToken(overrides, KEY); }
    private static String signedToken(Map<String, Object> overrides, RSAKey key) throws Exception {
        Map<String,Object> claims = new HashMap<>();
        claims.put("iss", ISSUER); claims.put("sub", "encounter-subject"); claims.put("aud", List.of("player-test", "player-internal"));
        claims.put("azp", "encounter-service"); claims.put("scope", "player:standing:write"); claims.put("player_id", PLAYER.toString());
        claims.put("iat", new Date()); claims.put("exp", Date.from(Instant.now().plusSeconds(300))); claims.putAll(overrides);
        var builder = new JWTClaimsSet.Builder(); claims.forEach(builder::claim);
        var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("fixture").build(), builder.build());
        jwt.sign(new RSASSASigner(key)); return "Bearer " + jwt.serialize();
    }
    private static RSAKey key() { try { return new RSAKeyGenerator(2048).keyID("fixture").generate(); } catch (Exception error) { throw new IllegalStateException(error); } }
    private static String jwks() {
        if (jwks == null) try {
            jwks = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            byte[] body = new JWKSet(KEY.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
            jwks.createContext("/jwks", exchange -> { exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length); try (var output=exchange.getResponseBody()) {output.write(body);} });
            jwks.start();
        } catch (Exception error) { throw new IllegalStateException(error); }
        return "http://127.0.0.1:" + jwks.getAddress().getPort() + "/jwks";
    }
}
