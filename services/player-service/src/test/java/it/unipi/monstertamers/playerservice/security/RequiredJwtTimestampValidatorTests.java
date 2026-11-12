package it.unipi.monstertamers.playerservice.security;

import static org.assertj.core.api.Assertions.assertThat;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

class RequiredJwtTimestampValidatorTests {
    private static final Instant NOW = Instant.parse("2026-11-12T12:00:00Z");
    private final RequiredJwtTimestampValidator validator = new RequiredJwtTimestampValidator(Clock.fixed(NOW, ZoneOffset.UTC));

    @Test void expirationToleranceIncludesThirtySecondsButNotThirtyOne() {
        assertThat(validator.validate(token(NOW.minusSeconds(120), NOW.minusSeconds(30), null)).hasErrors()).isFalse();
        assertThat(validator.validate(token(NOW.minusSeconds(120), NOW.minusSeconds(31), null)).hasErrors()).isTrue();
    }

    @Test void issuedAtToleranceIncludesThirtySecondsButNotThirtyOne() {
        assertThat(validator.validate(token(NOW.plusSeconds(30), NOW.plusSeconds(300), null)).hasErrors()).isFalse();
        assertThat(validator.validate(token(NOW.plusSeconds(31), NOW.plusSeconds(300), null)).hasErrors()).isTrue();
    }

    @Test void notBeforeToleranceIncludesThirtySecondsButNotThirtyOne() {
        assertThat(validator.validate(token(NOW, NOW.plusSeconds(300), NOW.plusSeconds(30))).hasErrors()).isFalse();
        assertThat(validator.validate(token(NOW, NOW.plusSeconds(300), NOW.plusSeconds(31))).hasErrors()).isTrue();
    }

    @Test void absentTimestampsAreRejected() {
        assertThat(validator.validate(token(null, NOW.plusSeconds(300), null)).hasErrors()).isTrue();
        assertThat(validator.validate(token(NOW, null, null)).hasErrors()).isTrue();
    }

    @Test void currentTokenIsValidWithoutOptionalNotBefore() {
        assertThat(validator.validate(token(NOW, NOW.plusSeconds(300), null)).hasErrors()).isFalse();
    }

    private static Jwt token(Instant issuedAt, Instant expiresAt, Instant notBefore) {
        var builder = Jwt.withTokenValue("validator-unit-fixture").header("alg", "RS256").subject("fixture");
        if (issuedAt != null) builder.issuedAt(issuedAt);
        if (expiresAt != null) builder.expiresAt(expiresAt);
        if (notBefore != null) builder.notBefore(notBefore);
        return builder.build();
    }
}
