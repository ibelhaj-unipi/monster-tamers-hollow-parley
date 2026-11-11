package it.unipi.monstertamers.playerservice.onboarding;

import java.time.Instant;
import java.util.Arrays;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

public final class OnboardingAuthorization {
    private final OnboardingSettings settings;
    private final String audience;
    public OnboardingAuthorization(OnboardingSettings settings,String audience){this.settings=settings;this.audience=audience;}
    public boolean allowed(Authentication authentication,HttpServletRequest request,boolean internal) {
        if(!request.isSecure() || !(authentication instanceof JwtAuthenticationToken token))return false;
        var jwt=token.getToken();var now=Instant.now();
        if(jwt.getExpiresAt()==null || jwt.getIssuedAt()==null || !jwt.getExpiresAt().isAfter(jwt.getIssuedAt())
                || jwt.getExpiresAt().isBefore(now.minusSeconds(30)) || jwt.getIssuedAt().isAfter(now.plusSeconds(30))
                || (jwt.getNotBefore()!=null && jwt.getNotBefore().isAfter(now.plusSeconds(30)))
                || jwt.getSubject()==null || jwt.getSubject().isBlank() || !jwt.getAudience().contains(audience))return false;
        if(!internal) return !blank(settings.webClientId()) && settings.webClientId().equals(jwt.getClaim("azp"))
                && !blank(settings.internalAudience()) && !jwt.getAudience().contains(settings.internalAudience());
        Object scope=jwt.getClaim("scope");
        return "GET".equals(request.getMethod()) && !blank(settings.internalAudience())
                && !settings.internalAudience().equals(audience) && jwt.getAudience().contains(settings.internalAudience())
                && !blank(settings.collectionClientId()) && settings.collectionClientId().equals(jwt.getClaim("azp"))
                && !blank(settings.collectionSubject()) && settings.collectionSubject().equals(jwt.getSubject())
                && scope instanceof String text && Arrays.asList(text.split(" ")).contains("player:onboarding:read");
    }
    private static boolean blank(String s){return s==null || s.isBlank();}
}
