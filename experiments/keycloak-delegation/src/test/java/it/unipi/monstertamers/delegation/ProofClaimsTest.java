package it.unipi.monstertamers.delegation;

import static org.junit.jupiter.api.Assertions.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.keycloak.representations.AccessToken;
import org.keycloak.util.JsonSerialization;

class ProofClaimsTest {
    static final long NOW = 1800000000L;
    AccessToken token() {
        var token = new AccessToken(); token.issuer("https://issuer"); token.subject("user");
        token.issuedFor("hollow-parley-web"); token.type("Bearer"); token.audience("player-service");
        token.iat(NOW - 60); token.exp(NOW + 60); return token;
    }
    ObjectNode raw(AccessToken token) { return JsonSerialization.mapper.valueToTree(token); }
    boolean valid(AccessToken token) { return ProofClaims.valid(token, raw(token), "https://issuer", NOW); }
    @Test void ordinaryProofIsAccepted() { assertTrue(valid(token())); }
    @Test void missingExpirationIsRejected() { var t=token(); t.exp(null); assertFalse(valid(t)); }
    @Test void missingIssuedAtIsRejected() { var t=token(); t.iat(null); assertFalse(valid(t)); }
    @Test void malformedNumericDatesAreRejected() {
        for (String field : new String[]{"exp","iat","nbf"}) {
            var t=token(); var json=raw(t); json.put(field,"1800000000");
            assertFalse(ProofClaims.valid(t,json,"https://issuer",NOW));
        }
    }
    @Test void exactThirtySecondExpirationToleranceIsAccepted() {
        var t=token(); t.iat(NOW-90); t.exp(NOW-30); assertTrue(valid(t));
        t.exp(NOW-31); assertFalse(valid(t));
    }
    @Test void exactThirtySecondFutureIssuanceToleranceIsAccepted() {
        var t=token(); t.iat(NOW+30); assertTrue(valid(t)); t.iat(NOW+31); assertFalse(valid(t));
    }
    @Test void optionalNotBeforeHasTheSameTolerance() {
        var t=token(); t.nbf(NOW+30); assertTrue(valid(t)); t.nbf(NOW+31); assertFalse(valid(t));
    }
    @Test void nonIncreasingLifetimeIsRejected() { var t=token(); t.exp(t.getIat()); assertFalse(valid(t)); }
    @Test void wrongIssuerAndAudienceAreRejected() {
        var t=token(); t.issuer("https://wrong"); assertFalse(valid(t));
        t=token(); t.audience("collection-service"); assertFalse(valid(t));
    }
    @Test void internalAudiencesAndServiceClientsAreRejected() {
        var t=token(); t.addAudience("player-service-internal"); assertFalse(valid(t));
        t=token(); t.issuedFor("encounter-service"); assertFalse(valid(t));
    }
    @Test void privilegedScopesAndNonStringSubjectsAreRejected() {
        var t=token(); t.setScope("openid player:snapshot:write"); assertFalse(valid(t));
        t=token(); var json=raw(t); json.put("sub",123);
        assertFalse(ProofClaims.valid(t,json,"https://issuer",NOW));
    }
    @Test void idTokensAndBlankSubjectsAreRejected() {
        var t=token(); t.type("ID"); assertFalse(valid(t)); t=token(); t.subject(" "); assertFalse(valid(t));
    }
}
