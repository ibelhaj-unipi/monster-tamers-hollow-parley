package it.unipi.monstertamers.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.concurrent.atomic.AtomicReference;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSSigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;
import reactor.netty.DisposableServer;
import reactor.netty.http.server.HttpServer;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GatewayIntegrationTests {
    private static final String ISSUER = "https://identity.example.test/auth/realms/hollow-parley";
    private static final String AUDIENCE = "hollow-parley-gateway";
    private static final String AUTHORIZED_PARTY = "hollow-parley-web";
    private static final String KEY_ID = "gateway-integration-test";
    private static final KeyPair SIGNING_KEY = createSigningKey();
    private static final String JWKS = createJwks();
    private static final AtomicReference<ForwardedRequest> PLAYER_REQUEST = new AtomicReference<>();
    private static final AtomicReference<ForwardedRequest> COLLECTION_REQUEST = new AtomicReference<>();
    private static final DisposableServer PLAYER = startUpstream("player", PLAYER_REQUEST);
    private static final DisposableServer COLLECTION = startUpstream("collection", COLLECTION_REQUEST);
    private static final DisposableServer KEYCLOAK = HttpServer.create()
        .host("127.0.0.1")
        .port(0)
        .route(routes -> routes.get("/jwks", (request, response) -> response
            .header("Content-Type", "application/json")
            .sendString(Mono.just(JWKS))))
        .bindNow();

    @LocalServerPort
    private int gatewayPort;

    private WebTestClient client;

    @DynamicPropertySource
    static void gatewayProperties(DynamicPropertyRegistry registry) {
        registry.add("GATEWAY_OIDC_ISSUER", () -> ISSUER);
        registry.add("GATEWAY_OIDC_JWK_SET_URI", () -> "http://127.0.0.1:" + KEYCLOAK.port() + "/jwks");
        registry.add("GATEWAY_OIDC_AUDIENCE", () -> AUDIENCE);
        registry.add("GATEWAY_CORS_ORIGINS", () -> "https://app.example.test");
        registry.add("PLAYER_SERVICE_URI", () -> "http://127.0.0.1:" + PLAYER.port());
        registry.add("COLLECTION_SERVICE_URI", () -> "http://127.0.0.1:" + COLLECTION.port());
    }

    @AfterAll
    static void stopUpstreams() {
        PLAYER.dispose();
        COLLECTION.dispose();
        KEYCLOAK.dispose();
    }

    @BeforeEach
    void createClient() {
        client = WebTestClient.bindToServer()
            .baseUrl("http://127.0.0.1:" + gatewayPort)
            .build();
    }

    @Test
    void routesPlayerAndCollectionRequestsAndPreservesRequestDetails() throws Exception {
        client.get().uri("/api/v1/players/42?include=profile")
            .headers(headers -> headers.setBearerAuth(token(AUDIENCE, AUTHORIZED_PARTY)))
            .exchange()
            .expectStatus().isOk()
            .expectBody(String.class).isEqualTo("player");

        assertThat(PLAYER_REQUEST.get().method()).isEqualTo("GET");
        assertThat(PLAYER_REQUEST.get().uri()).isEqualTo("/api/v1/players/42?include=profile");

        client.get().uri("/api/v1/species?limit=5")
            .headers(headers -> headers.setBearerAuth(token(AUDIENCE, AUTHORIZED_PARTY)))
            .exchange()
            .expectStatus().isOk()
            .expectBody(String.class).isEqualTo("collection");

        assertThat(COLLECTION_REQUEST.get().method()).isEqualTo("GET");
        assertThat(COLLECTION_REQUEST.get().uri()).isEqualTo("/api/v1/species?limit=5");

        client.get().uri("/api/v1/collection/me?limit=100")
            .headers(headers -> headers.setBearerAuth(token(AUDIENCE, AUTHORIZED_PARTY)))
            .exchange()
            .expectStatus().isOk();
        assertThat(COLLECTION_REQUEST.get().uri()).isEqualTo("/api/v1/collection?limit=100");

        client.get().uri("/api/v1/teams")
            .headers(headers -> headers.setBearerAuth(token(AUDIENCE, AUTHORIZED_PARTY)))
            .exchange()
            .expectStatus().isOk();
        assertThat(COLLECTION_REQUEST.get().uri()).isEqualTo("/api/v1/teams");
    }

    @Test
    void forwardsNamedTeamMethodsWithoutRewritingOrExposingInternalRoutes() throws Exception {
        String id = "28c11e3d-96c9-4ad9-848b-4b931e017204";
        for (String method : new String[] {"GET", "POST", "PUT", "DELETE"}) {
            String path = method.equals("POST") ? "/api/v1/teams" : "/api/v1/teams/" + id;
            client.method(org.springframework.http.HttpMethod.valueOf(method)).uri(path)
                .headers(headers -> headers.setBearerAuth(token(AUDIENCE, AUTHORIZED_PARTY)))
                .exchange().expectStatus().isOk();
            assertThat(COLLECTION_REQUEST.get().method()).isEqualTo(method);
            assertThat(COLLECTION_REQUEST.get().uri()).isEqualTo(path);
        }
        COLLECTION_REQUEST.set(null);
        client.get().uri("/api/v1/teams/" + id).exchange().expectStatus().isUnauthorized();
        client.get().uri("/internal/players/" + id + "/teams/" + id + "/snapshot")
            .headers(headers -> headers.setBearerAuth(token(AUDIENCE, AUTHORIZED_PARTY)))
            .exchange().expectStatus().isNotFound();
        assertThat(COLLECTION_REQUEST.get()).isNull();
    }

    @Test
    void deniesPrivateAndAdminPathsWithNotFound() {
        for (String path : new String[] {
                "/internal", "/internal/health", "/auth/admin", "/auth/admin/master/console",
                "/auth/realms/hollow-parley/admin"}) {
            client.get().uri(path).exchange().expectStatus().isNotFound();
        }
    }

    @Test
    void stripsSpoofedIdentityAndForwardingHeadersAndPropagatesCorrelationId() throws Exception {
        String correlationId = "gateway-test:correlation-42";
        client.get().uri("/api/v1/players/99")
            .headers(headers -> {
                headers.setBearerAuth(token(AUDIENCE, AUTHORIZED_PARTY));
                headers.set("X-Correlation-Id", correlationId);
                headers.set("X-Player-Id", "spoofed-player");
                headers.set("X-Encounter-Id", "spoofed-encounter");
                headers.set("Forwarded", "for=198.51.100.99;host=spoofed.example;proto=http");
                headers.set("X-Forwarded-For", "198.51.100.99");
                headers.set("X-Forwarded-Host", "spoofed.example");
                headers.set("X-Forwarded-Port", "1");
                headers.set("X-Forwarded-Proto", "http");
                headers.set("X-Real-IP", "198.51.100.99");
            })
            .exchange()
            .expectStatus().isOk()
            .expectHeader().valueEquals("X-Correlation-Id", correlationId);

        ForwardedRequest request = PLAYER_REQUEST.get();
        assertThat(request.header("X-Player-Id")).isNull();
        assertThat(request.header("X-Encounter-Id")).isNull();
        assertThat(request.header("Forwarded")).isNull();
        assertThat(request.header("X-Correlation-Id")).isEqualTo(correlationId);
        for (String name : new String[] {
                "X-Forwarded-For", "X-Forwarded-Host", "X-Forwarded-Port",
                "X-Forwarded-Proto", "X-Real-IP"}) {
            String value = request.header(name);
            if (value != null) {
                assertThat(value).as(name).doesNotContain("spoofed", "198.51.100.99");
            }
        }
    }

    @Test
    void allowsConfiguredCorsOriginAndRejectsOtherOrigins() {
        client.options().uri("/api/v1/players")
            .header("Origin", "https://app.example.test")
            .header("Access-Control-Request-Method", "GET")
            .header("Access-Control-Request-Headers", "authorization,x-correlation-id")
            .exchange()
            .expectStatus().isOk()
            .expectHeader().valueEquals("Access-Control-Allow-Origin", "https://app.example.test");

        client.options().uri("/api/v1/players")
            .header("Origin", "https://attacker.example.test")
            .header("Access-Control-Request-Method", "GET")
            .exchange()
            .expectStatus().isForbidden()
            .expectHeader().doesNotExist("Access-Control-Allow-Origin");
    }

    @Test
    void rejectsMissingMalformedWrongAudienceAndWrongAuthorizedPartyTokens() throws Exception {
        client.get().uri("/api/v1/players/42").exchange().expectStatus().isUnauthorized();
        assertUnauthorized("not.a.jwt");
        assertUnauthorized(token("some-other-audience", AUTHORIZED_PARTY));
        assertUnauthorized(token(AUDIENCE, "untrusted-client"));
    }

    private void assertUnauthorized(String token) {
        client.get().uri("/api/v1/players/42")
            .headers(headers -> headers.setBearerAuth(token))
            .exchange()
            .expectStatus().isUnauthorized();
    }

    private static String token(String audience, String authorizedParty) {
        try {
            Instant now = Instant.now();
            JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(ISSUER)
                .subject("integration-test-user")
                .audience(audience)
                .claim("azp", authorizedParty)
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(300)))
                .build();
            SignedJWT jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(KEY_ID).build(), claims);
            JWSSigner signer = new RSASSASigner((RSAPrivateKey) SIGNING_KEY.getPrivate());
            jwt.sign(signer);
            return jwt.serialize();
        } catch (Exception exception) {
            throw new IllegalStateException("Could not sign an integration-test token", exception);
        }
    }

    private static String createJwks() {
        RSAKey publicKey = new RSAKey.Builder((RSAPublicKey) SIGNING_KEY.getPublic())
            .keyID(KEY_ID)
            .build();
        return new JWKSet(publicKey).toString();
    }

    private static KeyPair createSigningKey() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (Exception exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    private static DisposableServer startUpstream(
            String name, AtomicReference<ForwardedRequest> capturedRequest) {
        return HttpServer.create()
            .host("127.0.0.1")
            .port(0)
            .route(routes -> routes.route(request -> true, (request, response) -> {
                capturedRequest.set(new ForwardedRequest(
                    request.method().name(),
                    request.uri(),
                    request.requestHeaders().get("X-Player-Id"),
                    request.requestHeaders().get("X-Encounter-Id"),
                    request.requestHeaders().get("Forwarded"),
                    request.requestHeaders().get("X-Correlation-Id"),
                    request.requestHeaders().get("X-Forwarded-For"),
                    request.requestHeaders().get("X-Forwarded-Host"),
                    request.requestHeaders().get("X-Forwarded-Port"),
                    request.requestHeaders().get("X-Forwarded-Proto"),
                    request.requestHeaders().get("X-Real-IP"),
                    request.requestHeaders().get("Content-Type")));
                return response.status(200).sendString(Mono.just(name)).then();
            }))
            .bindNow();
    }

    private record ForwardedRequest(
        String method,
        String uri,
        String playerId,
        String encounterId,
        String forwarded,
        String correlationId,
        String forwardedFor,
        String forwardedHost,
        String forwardedPort,
        String forwardedProto,
        String realIp,
        String contentType) {
        String header(String name) {
            return switch (name) {
                case "X-Player-Id" -> playerId;
                case "X-Encounter-Id" -> encounterId;
                case "Forwarded" -> forwarded;
                case "X-Correlation-Id" -> correlationId;
                case "X-Forwarded-For" -> forwardedFor;
                case "X-Forwarded-Host" -> forwardedHost;
                case "X-Forwarded-Port" -> forwardedPort;
                case "X-Forwarded-Proto" -> forwardedProto;
                case "X-Real-IP" -> realIp;
                case "Content-Type" -> contentType;
                default -> throw new IllegalArgumentException("Uncaptured header: " + name);
            };
        }
    }
}
