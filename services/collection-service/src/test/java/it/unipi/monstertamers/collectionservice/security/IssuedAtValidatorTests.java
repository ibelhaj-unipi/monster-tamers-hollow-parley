package it.unipi.monstertamers.collectionservice.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;

class IssuedAtValidatorTests {
	private static final Instant NOW = Instant.parse("2026-11-12T10:00:00Z");
	private static final Duration CLOCK_SKEW = Duration.ofSeconds(30);
	private static final OAuth2TokenValidator<Jwt> VALIDATOR = SecurityConfiguration.timestampValidator(
			Clock.fixed(NOW, ZoneOffset.UTC), CLOCK_SKEW);

	@Test
	void requiresIssuedAtAndExpirationClaims() {
		assertThat(VALIDATOR.validate(jwt(null, NOW.plusSeconds(300), null)).hasErrors()).isTrue();
		assertThat(VALIDATOR.validate(jwt(NOW, null, null)).hasErrors()).isTrue();
	}

	@Test
	void rejectsFutureIssuedAt() {
		assertThat(VALIDATOR.validate(jwt(NOW.plusSeconds(31), NOW.plusSeconds(300), null)).hasErrors()).isTrue();
	}

	@Test
	void rejectsExpiredTokensBeyondThirtySecondTolerance() {
		assertThat(VALIDATOR.validate(jwt(NOW.minusSeconds(120), NOW.minusSeconds(31), null)).hasErrors()).isTrue();
	}

	@Test
	void rejectsNotBeforeBeyondThirtySecondTolerance() {
		assertThat(VALIDATOR.validate(jwt(NOW, NOW.plusSeconds(300), NOW.plusSeconds(31))).hasErrors()).isTrue();
	}

	@Test
	void acceptsExactThirtySecondBoundariesForIssuedAtExpirationAndNotBefore() {
		assertThat(VALIDATOR.validate(jwt(NOW.plusSeconds(30), NOW.plusSeconds(300), NOW.plusSeconds(30))).hasErrors())
				.isFalse();
		assertThat(VALIDATOR.validate(jwt(NOW.minusSeconds(300), NOW.minusSeconds(30), null)).hasErrors()).isFalse();
		assertThat(VALIDATOR.validate(jwt(NOW.minusSeconds(300), NOW.plusSeconds(300), NOW.plusSeconds(30))).hasErrors())
				.isFalse();
	}

	private static Jwt jwt(Instant issuedAt, Instant expiresAt, Instant notBefore) {
		return Jwt.withTokenValue("test-token").header("alg", "RS256").subject("player")
				.issuedAt(issuedAt).expiresAt(expiresAt).notBefore(notBefore).build();
	}
}
