package it.unipi.monstertamers.collectionservice.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.web.SecurityFilterChain;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import it.unipi.monstertamers.collectionservice.api.ApiErrorWriter;

@Configuration
public class SecurityConfiguration {

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, ApiErrorWriter errors) throws Exception {
		var authenticationConverter = new JwtAuthenticationConverter();
		return http
				.csrf(csrf -> csrf.disable())
				.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.authorizeHttpRequests(authorize -> authorize
						.requestMatchers(HttpMethod.GET, "/api/v1/health").permitAll()
						.requestMatchers("/internal/**", "/api/v1/internal/**").denyAll()
						.anyRequest().authenticated())
				.exceptionHandling(exceptions -> exceptions
						.authenticationEntryPoint((request, response, exception) -> errors.write(request, response,
								org.springframework.http.HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Authentication required."))
						.accessDeniedHandler((request, response, exception) -> errors.write(request, response,
								org.springframework.http.HttpStatus.FORBIDDEN, "FORBIDDEN", "This operation is not available.")))
				.oauth2ResourceServer(resourceServer -> resourceServer.jwt(jwt -> jwt.jwtAuthenticationConverter(token -> {
					if (token.getSubject() == null || token.getSubject().isBlank()) {
						throw new InvalidBearerTokenException("A nonblank subject claim is required");
					}
					return authenticationConverter.convert(token);
				})))
				.build();
	}

	@Bean
	JwtDecoder collectionJwtDecoder(
			@Value("${spring.security.oauth2.resourceserver.jwt.jwk-set-uri}") String jwkSetUri,
			@Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuer,
			@Value("${spring.security.oauth2.resourceserver.jwt.audiences}") String audience) {
		NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(jwkSetUri).build();
		OAuth2TokenValidator<Jwt> audienceValidator = token -> token.getAudience().contains(audience)
				? OAuth2TokenValidatorResult.success()
				: failure("Required audience is missing");
		decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
				JwtValidators.createDefaultWithIssuer(issuer), audienceValidator,
						issuedAtValidator(Clock.systemUTC(), Duration.ofSeconds(60))));
		return decoder;
	}

	static OAuth2TokenValidator<Jwt> issuedAtValidator(Clock clock, Duration allowedClockSkew) {
		return token -> {
			Instant issuedAt = token.getIssuedAt();
			Instant expiresAt = token.getExpiresAt();
			Instant now = clock.instant();
			if (issuedAt == null || expiresAt == null || issuedAt.isAfter(now.plus(allowedClockSkew))
					|| !expiresAt.isAfter(issuedAt)) {
				return failure("Token must have a valid issued-at and expiration time");
			}
			return OAuth2TokenValidatorResult.success();
		};
	}

	private static OAuth2TokenValidatorResult failure(String description) {
		return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", description, null));
	}
}
