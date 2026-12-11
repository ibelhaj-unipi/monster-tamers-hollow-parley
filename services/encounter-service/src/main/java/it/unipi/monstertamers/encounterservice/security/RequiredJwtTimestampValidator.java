package it.unipi.monstertamers.encounterservice.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;

public final class RequiredJwtTimestampValidator implements OAuth2TokenValidator<Jwt> {
    private static final Duration TOLERANCE = Duration.ofSeconds(30);
    private static final OAuth2Error INVALID = new OAuth2Error("invalid_token", "JWT timestamp claims are invalid", null);
    private final Clock clock;

    public RequiredJwtTimestampValidator() {
        this(Clock.systemUTC());
    }

    RequiredJwtTimestampValidator(Clock clock) {
        this.clock = clock;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt jwt) {
        Object expiration = jwt.getClaims().get(JwtClaimNames.EXP);
        Object issuedAt = jwt.getClaims().get(JwtClaimNames.IAT);
        Object notBefore = jwt.getClaims().get(JwtClaimNames.NBF);
        Instant now = clock.instant();
        if (!(expiration instanceof Instant exp) || !(issuedAt instanceof Instant iat)
                || !exp.isAfter(iat) || exp.isBefore(now.minus(TOLERANCE))
                || iat.isAfter(now.plus(TOLERANCE))
                || (notBefore != null && (!(notBefore instanceof Instant nbf) || nbf.isAfter(now.plus(TOLERANCE))))) {
            return OAuth2TokenValidatorResult.failure(INVALID);
        }
        return OAuth2TokenValidatorResult.success();
    }
}
