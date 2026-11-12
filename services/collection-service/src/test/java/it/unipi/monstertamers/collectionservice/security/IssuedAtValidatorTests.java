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
	private static final OAuth2TokenValidator<Jwt> VALIDATOR = SecurityConfiguration.issuedAtValidator(
			Clock.fixed(NOW, ZoneOffset.UTC), Duration.ofSeconds(60));

	@Test
	void requiresIssuedAtAndExpirationClaims() {
		assertThat(VALIDATOR.validate(jwt(null, NOW.plusSeconds(300))).hasErrors()).isTrue();
		assertThat(VALIDATOR.validate(jwt(NOW, null)).hasErrors()).isTrue();
	}

	@Test
	void rejectsFutureIssuedAt() {
		assertThat(VALIDATOR.validate(jwt(NOW.plusSeconds(61), NOW.plusSeconds(300))).hasErrors()).isTrue();
	}

	@Test
	void acceptsAWellFormedIssuedAtAndExpirationPair() {
		assertThat(VALIDATOR.validate(jwt(NOW, NOW.plusSeconds(300))).hasErrors()).isFalse();
	}

	private static Jwt jwt(Instant issuedAt, Instant expiresAt) {
		return Jwt.withTokenValue("test-token").header("alg", "RS256").subject("player")
				.issuedAt(issuedAt).expiresAt(expiresAt).build();
	}
}
