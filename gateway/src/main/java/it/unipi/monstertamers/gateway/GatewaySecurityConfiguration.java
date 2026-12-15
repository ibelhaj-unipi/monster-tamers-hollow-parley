package it.unipi.monstertamers.gateway;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.ServerAuthenticationEntryPoint;
import org.springframework.http.HttpStatus;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsConfigurationSource;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

@Configuration
public class GatewaySecurityConfiguration {
    @Bean
    SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http) {
        ServerAuthenticationEntryPoint unauthorized = (exchange, failure) ->
            GatewayErrorHandler.write(exchange, HttpStatus.UNAUTHORIZED);
        return http
            .csrf(ServerHttpSecurity.CsrfSpec::disable)
            .cors(cors -> {})
            .authorizeExchange(exchange -> exchange
                .pathMatchers("/api/v1/health", "/auth/realms/hollow-parley/**", "/auth/resources/**").permitAll()
                .pathMatchers("/internal/**", "/api/v1/internal/**").denyAll()
                .pathMatchers("/auth/admin/**", "/auth/realms/*/admin/**").denyAll()
                .pathMatchers("/api/v1/**").authenticated()
                .anyExchange().denyAll())
            .exceptionHandling(exceptions -> exceptions
                .authenticationEntryPoint(unauthorized)
                .accessDeniedHandler((exchange, failure) -> GatewayErrorHandler.write(exchange, HttpStatus.FORBIDDEN)))
            .oauth2ResourceServer(resource -> resource
                .authenticationEntryPoint(unauthorized)
                .jwt(jwt -> {}))
            .build();
    }

    @Bean
    ReactiveJwtDecoder reactiveJwtDecoder(
            @Value("${spring.security.oauth2.resourceserver.jwt.jwk-set-uri}") String jwkSetUri,
            @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuer,
            @Value("${GATEWAY_OIDC_AUDIENCE:hollow-parley-gateway}") String audience) {
        NimbusReactiveJwtDecoder decoder = NimbusReactiveJwtDecoder.withJwkSetUri(jwkSetUri).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
            new JwtIssuerValidator(issuer),
            timestampValidator(Clock.systemUTC()),
            subjectValidator(),
            audienceValidator(audience),
            authorizedPartyValidator()));
        return decoder;
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(
            @Value("${GATEWAY_CORS_ORIGINS:http://localhost:5173}") String origins) {
        CorsConfiguration cors = new CorsConfiguration();
        cors.setAllowedOrigins(List.of(origins.split(",")));
        cors.setAllowedMethods(List.of(
            HttpMethod.GET.name(), HttpMethod.POST.name(), HttpMethod.PUT.name(),
            HttpMethod.PATCH.name(), HttpMethod.DELETE.name(), HttpMethod.OPTIONS.name()));
        cors.setAllowedHeaders(List.of(HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE,
            "Idempotency-Key", "X-Correlation-Id"));
        cors.setExposedHeaders(List.of(HttpHeaders.LOCATION, "X-Correlation-Id"));
        cors.setAllowCredentials(true);
        cors.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", cors);
        return source;
    }

    static OAuth2TokenValidator<Jwt> timestampValidator(Clock clock) {
        Duration skew = Duration.ofSeconds(30);
        JwtTimestampValidator timestamps = new JwtTimestampValidator(skew);
        timestamps.setClock(clock);
        return new DelegatingOAuth2TokenValidator<>(timestamps, token -> {
            Instant issuedAt = token.getIssuedAt();
            Instant expiresAt = token.getExpiresAt();
            Object notBefore = token.getClaims().get(JwtClaimNames.NBF);
            if (issuedAt == null || expiresAt == null
                || !expiresAt.isAfter(issuedAt)
                || issuedAt.isAfter(clock.instant().plus(skew))
                || (notBefore instanceof Instant nbf && nbf.isAfter(clock.instant().plus(skew)))) {
                return OAuth2TokenValidatorResult.failure(
                    new OAuth2Error("invalid_token", "JWT timestamp claims are invalid", null));
            }
            return OAuth2TokenValidatorResult.success();
        });
    }

    static OAuth2TokenValidator<Jwt> subjectValidator() {
        return token -> token.getClaims().get(JwtClaimNames.SUB) instanceof String subject && !subject.isBlank()
            ? OAuth2TokenValidatorResult.success()
            : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Subject is required", null));
    }

    static OAuth2TokenValidator<Jwt> audienceValidator(String audience) {
        return token -> token.getAudience() != null && token.getAudience().contains(audience)
            ? OAuth2TokenValidatorResult.success()
            : OAuth2TokenValidatorResult.failure(
                new OAuth2Error("invalid_token", "Required audience is missing", null));
    }

    private static OAuth2TokenValidator<Jwt> authorizedPartyValidator() {
        return token -> "hollow-parley-web".equals(token.getClaimAsString("azp"))
            ? OAuth2TokenValidatorResult.success()
            : OAuth2TokenValidatorResult.failure(
                new OAuth2Error("invalid_token", "Required authorized party is missing", null));
    }
}
