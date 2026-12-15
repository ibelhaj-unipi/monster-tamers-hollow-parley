package it.unipi.monstertamers.delegation;

import com.fasterxml.jackson.databind.JsonNode;
import org.keycloak.representations.AccessToken;

final class ProofClaims {
    private ProofClaims() { }
    static boolean valid(AccessToken token, JsonNode raw, String issuer, long now) {
        if (token == null || raw == null || !raw.isObject() || !raw.path("sub").isTextual() || !raw.has("exp") || !raw.get("exp").isIntegralNumber()
                || !raw.has("iat") || !raw.get("iat").isIntegralNumber()
                || (raw.has("nbf") && !raw.get("nbf").isIntegralNumber())) return false;
        if (!issuer.equals(token.getIssuer()) || !"hollow-parley-web".equals(token.getIssuedFor())
                || !"Bearer".equals(token.getType()) || !token.hasAudience("player-service")
                || token.getSubject() == null || token.getSubject().isBlank() || token.getExp() == null || token.getIat() == null
                || token.getExp() <= token.getIat() || token.getExp() < now - 30 || token.getIat() > now + 30
                || (token.getNbf() != null && token.getNbf() > now + 30)) return false;
        if (token.getScope() != null) {
            for (String scope : token.getScope().split(" ")) {
                if (scope.startsWith("player:") || scope.startsWith("collection:") || scope.startsWith("encounter:")) return false;
            }
        }
        for (String audience : token.getAudience()) if (audience.endsWith("-internal")) return false;
        return true;
    }
}
