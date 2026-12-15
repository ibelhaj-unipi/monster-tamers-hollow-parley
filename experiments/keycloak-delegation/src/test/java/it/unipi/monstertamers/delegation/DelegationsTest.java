package it.unipi.monstertamers.delegation;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.net.URI;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.ws.rs.WebApplicationException;
import org.junit.jupiter.api.Test;
import org.keycloak.connections.jpa.JpaConnectionProvider;
import org.keycloak.http.HttpRequest;
import org.keycloak.models.KeycloakContext;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.RealmModel;

class DelegationsTest {
    @Test void disabledProviderDoesNotAuthenticateOrTouchStorage() {
        var session = mock(KeycloakSession.class);
        var api = new Delegations(session, Settings.load(Map.of()));
        var failure = assertThrows(WebApplicationException.class, () -> api.recover(UUID.randomUUID().toString()));
        assertEquals(404, failure.getResponse().getStatus()); verifyNoInteractions(session);
    }
    @Test void cleartextRequestsAreRejectedBeforeClientAuthentication() {
        var session = mock(KeycloakSession.class); var context = mock(KeycloakContext.class);
        var request = mock(HttpRequest.class); var uri = mock(jakarta.ws.rs.core.UriInfo.class);
        when(session.getContext()).thenReturn(context); when(context.getHttpRequest()).thenReturn(request);
        when(request.getUri()).thenReturn(uri); when(uri.getRequestUri()).thenReturn(URI.create("http://localhost/test"));
        var api = new Delegations(session, new Settings(true,"https://issuer", "encounter-service", null,300,null));
        assertEquals(403, assertThrows(WebApplicationException.class, () -> api.recover(UUID.randomUUID().toString())).getResponse().getStatus());
        verify(context, never()).getRequestHeaders(); verify(session, never()).getProvider(JpaConnectionProvider.class);
    }
    @Test void settingsFailClosedOnUnsupportedLifetimeOrInsecureOrigin() {
        assertFalse(Settings.load(Map.of("MT_DELEGATION_ENABLED","false")).enabled());
        assertThrows(IllegalArgumentException.class, () -> Settings.load(Map.of("MT_DELEGATION_ENABLED","true",
                "MT_DELEGATION_ISSUER","https://issuer", "MT_DELEGATION_PLAYER_ORIGIN","http://player", "MT_DELEGATION_SECONDS","300")));
        assertThrows(IllegalArgumentException.class, () -> Settings.load(Map.of("MT_DELEGATION_ENABLED","true",
                "MT_DELEGATION_ISSUER","https://issuer", "MT_DELEGATION_PLAYER_ORIGIN","https://player", "MT_DELEGATION_SECONDS","3601")));
    }
}
