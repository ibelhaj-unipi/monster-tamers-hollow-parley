package it.unipi.monstertamers.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.core.env.Environment;

@SpringBootTest(properties = {
    "GATEWAY_PORT=0",
    "GATEWAY_OIDC_ISSUER=https://identity.example.test/auth/realms/hollow-parley",
    "GATEWAY_OIDC_JWK_SET_URI=http://keycloak:8080/auth/realms/hollow-parley/protocol/openid-connect/certs",
    "PLAYER_SERVICE_URI=https://player-service:8443",
    "COLLECTION_SERVICE_URI=https://collection-service:8443",
    "KEYCLOAK_SERVICE_URI=http://keycloak:8080"
})
class GatewayRuntimeConfigurationTests {
    @Autowired
    private Environment environment;

    @Autowired
    private RouteLocator routeLocator;

    @Test
    void resolvesIssuerAndJwkEndpointForKeycloak() {
        assertThat(environment.getRequiredProperty(
            "spring.security.oauth2.resourceserver.jwt.issuer-uri"))
            .isEqualTo("https://identity.example.test/auth/realms/hollow-parley");
        assertThat(environment.getRequiredProperty(
            "spring.security.oauth2.resourceserver.jwt.jwk-set-uri"))
            .isEqualTo("http://keycloak:8080/auth/realms/hollow-parley/protocol/openid-connect/certs");
    }

    @Test
    void resolvesOnlyPublicApiAndKeycloakRoutes() {
        Map<String, URI> routes = routeLocator.getRoutes()
            .collectMap(Route::getId, Route::getUri)
            .block();

        assertThat(routes).containsOnlyKeys("player", "collection", "player-collection", "player-team", "keycloak");
        assertThat(routes).containsEntry("player", URI.create("https://player-service:8443"));
        assertThat(routes).containsEntry("collection", URI.create("https://collection-service:8443"));
        assertThat(routes).containsEntry("player-collection", URI.create("https://collection-service:8443"));
        assertThat(routes).containsEntry("player-team", URI.create("https://collection-service:8443"));
        assertThat(routes).containsEntry("keycloak", URI.create("http://keycloak:8080"));
    }
}
