package it.unipi.monstertamers.playerservice.reward;

import java.util.Arrays;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

@Component
public class RewardAuthorization {
    private final RewardSettings settings;
    private final String publicAudience;

    public RewardAuthorization(RewardSettings settings, @Value("${PLAYER_OIDC_AUDIENCE:}") String publicAudience) {
        this.settings = settings;
        this.publicAudience = publicAudience;
    }

    public boolean internal(Authentication authentication, HttpServletRequest request) {
        if (!request.isSecure() || !(authentication instanceof JwtAuthenticationToken token)
                || blank(settings.internalAudience()) || settings.internalAudience().equals(publicAudience)
                || blank(settings.encounterClientId()) || blank(settings.encounterSubject())) {
            return false;
        }
        var jwt = token.getToken();
        Object scopeClaim = jwt.getClaim("scope");
        String scope = scopeClaim instanceof String text ? text : null;
        String requiredScope = request.getMethod().equals("GET") ? "player:standing:read" : "player:standing:write";
        return jwt.getAudience().contains(settings.internalAudience())
                && settings.encounterClientId().equals(jwt.getClaim("azp"))
                && settings.encounterSubject().equals(jwt.getSubject())
                && scope != null && Arrays.asList(scope.split(" ")).contains(requiredScope)
                && jwt.getClaim("player_id") instanceof String;
    }

    public boolean publicApi(Authentication authentication) {
        return authentication instanceof JwtAuthenticationToken token
                && (blank(settings.internalAudience()) || !token.getToken().getAudience().contains(settings.internalAudience()))
                && !(settings.encounterClientId() != null && settings.encounterClientId().equals(token.getToken().getClaim("azp"))
                    && settings.encounterSubject() != null && settings.encounterSubject().equals(token.getToken().getSubject()));
    }

    private static boolean blank(String value) { return value == null || value.isBlank(); }
}
