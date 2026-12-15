package it.unipi.monstertamers.encounterservice.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Stateless JWT resource server. Every /api/** route needs a valid user token; Encounter exposes no internal grant API,
 * so /internal/** is denied outright (as is anything unknown).
 */
@Configuration
public class SecurityConfiguration {

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
		var authenticationConverter = new JwtAuthenticationConverter();
		var timestamps = new RequiredJwtTimestampValidator();
		return http
			.csrf(csrf -> csrf.disable())
			.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.exceptionHandling(errors -> errors
				.authenticationEntryPoint((request, response, error) -> ErrorWriter.write(response, 401, "UNAUTHENTICATED"))
				.accessDeniedHandler((request, response, error) -> ErrorWriter.write(response, 403, "FORBIDDEN")))
			.authorizeHttpRequests(authorize -> authorize
				.requestMatchers("/internal/**").denyAll()
				.requestMatchers("/api/**").authenticated()
				.anyRequest().denyAll())
			.oauth2ResourceServer(resourceServer -> resourceServer
				.authenticationEntryPoint((request, response, error) -> ErrorWriter.write(response, 401, "UNAUTHENTICATED"))
				.accessDeniedHandler((request, response, error) -> ErrorWriter.write(response, 403, "FORBIDDEN"))
				.jwt(jwt -> jwt.jwtAuthenticationConverter(token -> {
					if (timestamps.validate(token).hasErrors()) {
						throw new InvalidBearerTokenException("JWT timestamp claims are invalid");
					}
					if (token.getSubject() == null || token.getSubject().isBlank()) {
						throw new InvalidBearerTokenException("A nonblank subject claim is required");
					}
					if (token.getIssuer() == null) {
						throw new InvalidBearerTokenException("An issuer claim is required");
					}
					return authenticationConverter.convert(token);
				})))
			.build();
	}

}
