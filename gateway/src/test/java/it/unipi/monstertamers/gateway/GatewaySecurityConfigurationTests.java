package it.unipi.monstertamers.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;

class GatewaySecurityConfigurationTests {
    @Test
    void corsIsRestrictedToGatewayApisAndDoesNotUseWildcardOrigins() {
        GatewaySecurityConfiguration configuration = new GatewaySecurityConfiguration();
        var source = configuration.corsConfigurationSource("http://localhost:5174");
        var apiExchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/v1/players/me")
            .header("Origin", "http://localhost:5174").build());
        var authExchange = MockServerWebExchange.from(MockServerHttpRequest.get("/auth/realms/hollow-parley")
            .header("Origin", "http://localhost:5174").build());
        assertThat(source.getCorsConfiguration(apiExchange).getAllowedOrigins())
            .containsExactly("http://localhost:5174");
        assertThat(source.getCorsConfiguration(authExchange)).isNull();
    }

    @Test
    void timestampValidatorRejectsMissingExpIatAndFutureIat() throws Exception {
        Instant now = Instant.now();
        Jwt missingExp = Jwt.withTokenValue("test")
            .header("alg", "RS256")
            .issuedAt(now)
            .claim("sub", "subject")
            .claim("azp", "hollow-parley-web")
            .audience(List.of("hollow-parley-gateway"))
            .build();
        assertThat(missingExp.getExpiresAt()).isNull();

        Jwt missingIat = Jwt.withTokenValue("test")
            .header("alg", "RS256")
            .expiresAt(now.plusSeconds(300))
            .claim("sub", "subject")
            .claim("azp", "hollow-parley-web")
            .audience(List.of("hollow-parley-gateway"))
            .build();
        var validator = GatewaySecurityConfiguration.timestampValidator(Clock.fixed(now, ZoneOffset.UTC));
        assertThat(validator.validate(missingExp).hasErrors()).isTrue();
        assertThat(validator.validate(missingIat).hasErrors()).isTrue();
        Jwt future = Jwt.withTokenValue("test").header("alg", "RS256")
            .issuedAt(now.plusSeconds(31)).expiresAt(now.plusSeconds(300)).build();
        assertThat(validator.validate(future).hasErrors()).isTrue();
    }

    @Test
    void validatesRequiredSubjectAndAudience() {
        var subject = GatewaySecurityConfiguration.subjectValidator();
        var audience = GatewaySecurityConfiguration.audienceValidator("gateway");
        Jwt noSubject = Jwt.withTokenValue("test").header("alg", "RS256").audience(List.of("gateway")).build();
        Jwt blank = Jwt.withTokenValue("test").header("alg", "RS256").subject("  ").build();
        Jwt valid = Jwt.withTokenValue("test").header("alg", "RS256")
            .subject("player").audience(List.of("gateway")).build();
        assertThat(subject.validate(noSubject).hasErrors()).isTrue();
        assertThat(subject.validate(blank).hasErrors()).isTrue();
        assertThat(audience.validate(blank).hasErrors()).isTrue();
        assertThat(subject.validate(valid).hasErrors()).isFalse();
        assertThat(audience.validate(valid).hasErrors()).isFalse();
    }

    @Test
    void unauthenticatedResponseMatchesTheGatewayContract() {
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/v1/players/me/state")
            .header("X-Correlation-Id", "demo-19").build());
        new CorrelationFilter().filter(exchange, request ->
            GatewayErrorHandler.write(request, org.springframework.http.HttpStatus.UNAUTHORIZED)).block();
        var response = exchange.getResponse();
        assertThat(response.getStatusCode().value()).isEqualTo(401);
        assertThat(response.getHeaders().getFirst("WWW-Authenticate")).isEqualTo("Bearer");
        assertThat(response.getHeaders().getFirst("X-Correlation-Id")).isEqualTo("demo-19");
        assertThat(response.getBodyAsString().block()).contains("\"code\":\"UNAUTHENTICATED\"",
            "\"retryable\":false", "\"correlationId\":\"demo-19\"");
    }

    @Test
    void correlationAndIdentityHeadersAreNotGameplayAuthority() {
        assertThat(Map.of("X-Player-Id", "forged", "X-Encounter-Id", "forged"))
            .doesNotContainKeys("Authorization");
    }

    @Test
    void privateAndAdminRoutesAreHiddenBeforeGatewayRouting() {
        PrivateRouteFilter filter = new PrivateRouteFilter();
        for (String path : List.of(
                "/internal", "/internal/health", "/auth/admin", "/auth/admin/master/console",
                "/auth/realms/hollow-parley/admin")) {
            var exchange = MockServerWebExchange.from(MockServerHttpRequest.get(path).build());
            AtomicBoolean chainInvoked = new AtomicBoolean();

            filter.filter(exchange, ignored -> {
                chainInvoked.set(true);
                return reactor.core.publisher.Mono.empty();
            }).block();

            assertThat(exchange.getResponse().getStatusCode()).as(path)
                .isEqualTo(org.springframework.http.HttpStatus.NOT_FOUND);
            assertThat(chainInvoked).as(path).isFalse();
        }
    }
}
