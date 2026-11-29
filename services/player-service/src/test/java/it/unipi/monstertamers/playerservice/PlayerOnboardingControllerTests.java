package it.unipi.monstertamers.playerservice;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.*;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.*;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.*;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import it.unipi.monstertamers.playerservice.onboarding.*;
import it.unipi.monstertamers.playerservice.player.domain.Player;
import it.unipi.monstertamers.playerservice.player.persistence.PlayerRepository;
import it.unipi.monstertamers.playerservice.security.SecurityConfiguration;
import static it.unipi.monstertamers.playerservice.onboarding.Onboarding.*;

@WebMvcTest(OnboardingController.class)
@ImportAutoConfiguration(ServletWebSecurityAutoConfiguration.class)
@Import({OnboardingService.class,SecurityConfiguration.class})
class PlayerOnboardingControllerTests {
    static final String ISSUER="https://issuer.example";
    static final UUID PLAYER=UUID.randomUUID(),GRANT=UUID.randomUUID();
    static final RSAKey KEY=key();
    static HttpServer jwks;
    static final String PUBLIC="/api/v1/players/me/onboarding";
    static final String INTERNAL="/internal/v1/players/"+PLAYER+"/onboarding";
    @Autowired MockMvc mvc;
    @MockitoBean PlayerRepository players;
    @MockitoBean OnboardingRepository repository;
    @MockitoBean CollectionStarterClient collection;
    @DynamicPropertySource static void config(DynamicPropertyRegistry r) {
        r.add("PLAYER_OIDC_ISSUER",()->ISSUER);r.add("PLAYER_OIDC_AUDIENCE",()->"player-test");
        r.add("PLAYER_OIDC_JWK_SET_URI",PlayerOnboardingControllerTests::jwks);
        r.add("player.onboarding.collection-subject",()->"collection-account");
        r.add("player.rewards.internal-audience",()->"player-reward-internal");
        r.add("player.rewards.encounter-client-id",()->"encounter-service");
        r.add("player.rewards.encounter-subject",()->"encounter-account");
    }
    @BeforeEach void fixtures() {
        when(players.findByOidcIdentity(ISSUER,"human")).thenReturn(Optional.of(new Player(PLAYER,ISSUER,"human",null,null,null)));
        when(repository.start(PLAYER,"key",RULES)).thenReturn(new Ack(GRANT,"PENDING"));
        when(repository.source(PLAYER)).thenReturn(new Source(PLAYER,GRANT,RULES,POLICY,true,true));
    }
    @AfterAll static void stop(){if(jwks!=null)jwks.stop(0);}
    static RSAKey key(){try{return new RSAKeyGenerator(2048).keyID("onboarding").generate();}catch(Exception e){throw new IllegalStateException(e);}}
    static String jwks(){
        if(jwks==null)try{
            // Loopback HTTP fixture tests JWT validation, not deployment TLS.
            jwks=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
            byte[] body=new JWKSet(KEY.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
            jwks.createContext("/jwks",e->{e.getResponseHeaders().set("Content-Type","application/json");e.sendResponseHeaders(200,body.length);try(var out=e.getResponseBody()){out.write(body);}});jwks.start();
        }catch(Exception e){throw new IllegalStateException(e);}
        return "http://127.0.0.1:"+jwks.getAddress().getPort()+"/jwks";
    }
    static String token(Map<String,Object> changes) throws Exception {
        Map<String,Object> claims=new HashMap<>();claims.put("iss",ISSUER);claims.put("sub","human");claims.put("aud",List.of("player-test"));
        claims.put("azp","hollow-parley-web");claims.put("iat",Date.from(Instant.now().minusSeconds(1)));claims.put("exp",Date.from(Instant.now().plusSeconds(300)));
        changes.forEach((k,v)->{if(v==null)claims.remove(k);else claims.put(k,v);});
        var builder=new JWTClaimsSet.Builder();claims.forEach(builder::claim);
        var jwt=new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(KEY.getKeyID()).build(),builder.build());jwt.sign(new RSASSASigner(KEY));return "Bearer "+jwt.serialize();
    }
    static String user() throws Exception{return token(Map.of());}
    static Map<String,Object> serviceClaims(){return Map.of("sub","collection-account","azp","collection-service",
            "aud",List.of("player-test","player-service-internal"),"scope","player:onboarding:read");}
    @Test void startUsesOnlyValidatedIdentityAndReturnsStable202() throws Exception {
        for(int i=0;i<2;i++)mvc.perform(post(PUBLIC).secure(true).header("Authorization",user()).header("Idempotency-Key","key")
                .contentType("application/json").content("{\"rulesVersion\":\"v1.0\"}"))
                .andExpect(status().isAccepted()).andExpect(header().exists("X-Correlation-Id"))
                .andExpect(jsonPath("$.onboardingId").value(GRANT.toString())).andExpect(jsonPath("$.status").value("PENDING"));
        verify(repository,times(2)).start(PLAYER,"key",RULES);verifyNoInteractions(collection);
    }
    @Test void rejectsSpeciesResultsIdentityAndUnknownOrDuplicateFields() throws Exception {
        for(String body:List.of("{\"rulesVersion\":\"v1.0\",\"species\":[\"Cragmaw\"]}",
                "{\"rulesVersion\":\"v1.0\",\"playerId\":\""+PLAYER+"\"}","{\"rulesVersion\":\"v1.0\",\"status\":\"READY\"}",
                "{\"rulesVersion\":\"v1.0\",\"rulesVersion\":\"v1.0\"}","{\"rulesVersion\":1}","{}","null","[]","{bad"))
            mvc.perform(post(PUBLIC).secure(true).header("Authorization",user()).header("Idempotency-Key","key").contentType("application/json").content(body))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        verifyNoInteractions(repository);
    }
    @Test void rejectsMissingAndMalformedKeysAndUnprovisionedIdentity() throws Exception {
        for(String key:List.of("","bad key","x".repeat(129)))mvc.perform(post(PUBLIC).secure(true).header("Authorization",user())
                .header("Idempotency-Key",key).contentType("application/json").content("{\"rulesVersion\":\"v1.0\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(PUBLIC).secure(true).header("Authorization",user()).contentType("application/json").content("{\"rulesVersion\":\"v1.0\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(PUBLIC).secure(true).header("Authorization",token(Map.of("sub","other"))).header("Idempotency-Key","key")
                .contentType("application/json").content("{\"rulesVersion\":\"v1.0\"}"))
                .andExpect(status().isNotFound());
        verifyNoInteractions(repository);
    }
    @Test void missingMalformedWrongIssuerAndWrongAudienceAreUnauthorized() throws Exception {
        mvc.perform(post(PUBLIC).secure(true)).andExpect(status().isUnauthorized());
        for(String value:List.of("Bearer broken",token(Map.of("iss","https://wrong.example")),token(Map.of("aud",List.of("wrong")))))
            mvc.perform(post(PUBLIC).secure(true).header("Authorization",value)).andExpect(status().isUnauthorized());
        verifyNoInteractions(repository);
    }
    @Test void missingTimestampsAndExactSkewAreEnforced() throws Exception {
        for(String missing:List.of("iat","exp")){
            Map<String,Object> c=new HashMap<>();c.put(missing,null);
            mvc.perform(post(PUBLIC).secure(true).header("Authorization",token(c))).andExpect(status().isUnauthorized());
        }
        for(Map<String,Object> c:List.of(Map.<String,Object>of("iat",Date.from(Instant.now().plusSeconds(40))),
                Map.<String,Object>of("iat",Date.from(Instant.now().minusSeconds(400)),"exp",Date.from(Instant.now().minusSeconds(31))),
                Map.<String,Object>of("nbf",Date.from(Instant.now().plusSeconds(40)))))
            mvc.perform(post(PUBLIC).secure(true).header("Authorization",token(c))).andExpect(status().isUnauthorized());
        mvc.perform(post(PUBLIC).secure(true).header("Authorization",token(Map.of("iat",Date.from(Instant.now().minusSeconds(400)),"exp",Date.from(Instant.now().minusSeconds(29)))))
                .header("Idempotency-Key","key").contentType("application/json").content("{\"rulesVersion\":\"v1.0\"}")).andExpect(status().isAccepted());
    }
    @Test void serviceTokensWrongWebClientsAndPlaintextCannotStart() throws Exception {
        for(Map<String,Object> c:List.of(serviceClaims(),Map.<String,Object>of("azp","other"),Map.<String,Object>of("aud",List.of("player-test","player-service-internal"))))
            mvc.perform(post(PUBLIC).secure(true).header("Authorization",token(c))).andExpect(status().isForbidden());
        mvc.perform(post(PUBLIC).header("Authorization",user())).andExpect(status().isForbidden());
        verifyNoInteractions(repository);
    }
    @Test void collectionReadsOnlyAuthenticatedSingleSourceRecord() throws Exception {
        mvc.perform(get(INTERNAL).secure(true).header("Authorization",token(serviceClaims())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.playerId").value(PLAYER.toString()))
                .andExpect(jsonPath("$.grantId").value(GRANT.toString())).andExpect(jsonPath("$.charterSelected").value(true));
        verify(repository).source(PLAYER);verifyNoInteractions(collection);
    }
    @Test void collectionSourceRequiresCentralizedTimestampValidation() throws Exception {
        for(String missing:List.of("exp","iat")) {
            var claims=new HashMap<>(serviceClaims());claims.put(missing,null);
            mvc.perform(get(INTERNAL).secure(true).header("Authorization",token(claims))).andExpect(status().isUnauthorized());
        }
        for(Map<String,Object> invalid:List.of(
                Map.<String,Object>of("iat",Date.from(Instant.now().minusSeconds(120)),"exp",Date.from(Instant.now().minusSeconds(45))),
                Map.<String,Object>of("iat",Date.from(Instant.now().plusSeconds(120))),
                Map.<String,Object>of("nbf",Date.from(Instant.now().plusSeconds(45))))) {
            var claims=new HashMap<>(serviceClaims());claims.putAll(invalid);
            mvc.perform(get(INTERNAL).secure(true).header("Authorization",token(claims))).andExpect(status().isUnauthorized());
        }
        for(String name:List.of("exp","iat","nbf")) {
            var claims=new HashMap<>(serviceClaims());claims.put("iss",ISSUER);
            claims.put("iat",Instant.now().minusSeconds(1).getEpochSecond());
            claims.put("exp",Instant.now().plusSeconds(300).getEpochSecond());claims.put(name,"invalid");
            var jwt=new JWSObject(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(KEY.getKeyID()).build(),new Payload(claims));
            jwt.sign(new RSASSASigner(KEY));
            mvc.perform(get(INTERNAL).secure(true).header("Authorization","Bearer "+jwt.serialize())).andExpect(status().isUnauthorized());
        }
        verifyNoInteractions(players,repository,collection);
    }
    @Test void collectionSourceAcceptsExpirationWithinClockTolerance() throws Exception {
        var claims=new HashMap<>(serviceClaims());
        claims.put("iat",Date.from(Instant.now().minusSeconds(120)));
        claims.put("exp",Date.from(Instant.now().minusSeconds(20)));
        mvc.perform(get(INTERNAL).secure(true).header("Authorization",token(claims)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.grantId").value(GRANT.toString()));
        verify(repository).source(PLAYER);verifyNoInteractions(players,collection);
    }
    @Test void wrongClientSubjectScopeAndUserCannotReadInternal() throws Exception {
        for(Map<String,Object> change:List.of(Map.<String,Object>of("azp","encounter-service"),Map.<String,Object>of("sub","other-account"),Map.<String,Object>of("scope","player:standing:read"),Map.<String,Object>of("aud",List.of("player-test")))) {
            var claims=new HashMap<>(serviceClaims());claims.putAll(change);
            mvc.perform(get(INTERNAL).secure(true).header("Authorization",token(claims))).andExpect(status().isForbidden());
        }
        mvc.perform(get(INTERNAL).secure(true).header("Authorization",user())).andExpect(status().isForbidden());
        mvc.perform(get(INTERNAL).header("Authorization",token(serviceClaims()))).andExpect(status().isForbidden());
        mvc.perform(get("/internal/v1/players").secure(true).header("Authorization",token(serviceClaims()))).andExpect(status().isForbidden());
        verifyNoInteractions(repository);
    }
    @Test void errorEnvelopeSharesSafeCorrelationAndDoesNotExposeDependencies() throws Exception {
        when(repository.start(PLAYER,"key",RULES)).thenThrow(OnboardingException.unavailable());
        mvc.perform(post(PUBLIC).secure(true).header("Authorization",user()).header("Idempotency-Key","key").header("X-Correlation-Id","trace-42")
                .contentType("application/json").content("{\"rulesVersion\":\"v1.0\"}"))
                .andExpect(status().isServiceUnavailable()).andExpect(header().string("X-Correlation-Id","trace-42"))
                .andExpect(jsonPath("$.correlationId").value("trace-42")).andExpect(jsonPath("$.retryable").value(true));
    }
    @Test void failedIdentityDatabaseReturnsSanitizedRetryableError() throws Exception {
        when(players.findByOidcIdentity(ISSUER,"human")).thenThrow(new org.springframework.dao.DataAccessResourceFailureException("private-database-address"));
        mvc.perform(post(PUBLIC).secure(true).header("Authorization",user()).header("Idempotency-Key","key")
                .contentType("application/json").content("{\"rulesVersion\":\"v1.0\"}"))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.retryable").value(true))
                .andExpect(jsonPath("$.message").value("DEPENDENCY_UNAVAILABLE"));
        verifyNoInteractions(repository);
    }
    @Test void rewardAndOnboardingCredentialsCannotCrossTheirRouteBoundaries() throws Exception {
        mvc.perform(post(PUBLIC).secure(true).header("Authorization",token(Map.of("aud",List.of("player-test","player-reward-internal")))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/internal/v1/encounter-standing/"+UUID.randomUUID()).secure(true).header("Authorization",token(serviceClaims())))
                .andExpect(status().isForbidden());
        var encounter=Map.<String,Object>of("sub","encounter-account","azp","encounter-service",
                "aud",List.of("player-test","player-reward-internal"),"scope","player:standing:read","player_id",PLAYER.toString());
        mvc.perform(get(INTERNAL).secure(true).header("Authorization",token(encounter))).andExpect(status().isForbidden());
        verifyNoInteractions(repository);
    }
}
