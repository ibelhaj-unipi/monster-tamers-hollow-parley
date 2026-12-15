package it.unipi.monstertamers.delegation;

import java.net.http.HttpRequest;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.keycloak.connections.jpa.JpaConnectionProvider;
import org.keycloak.events.EventBuilder;
import org.keycloak.events.EventType;
import org.keycloak.jose.jws.JWSInput;
import org.keycloak.models.ClientModel;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.UserSessionModel;
import org.keycloak.models.jpa.entities.ClientEntity;
import org.keycloak.protocol.oidc.utils.AuthorizeClientUtil;
import org.keycloak.representations.AccessToken;
import org.keycloak.services.cors.Cors;
import org.keycloak.services.managers.AuthenticationManager;
import org.keycloak.util.JsonSerialization;

@jakarta.enterprise.inject.Vetoed
@jakarta.ws.rs.ext.Provider
@Produces(MediaType.APPLICATION_JSON)
public final class Delegations {
    private final KeycloakSession session;
    private final Settings settings;
    Delegations(KeycloakSession session, Settings settings) { this.session = session; this.settings = settings; }

    @PUT @Path("reservations/{reservation}") @Consumes(MediaType.APPLICATION_JSON)
    public Response reserve(@PathParam("reservation") String reservation, String body) {
        ClientModel caller = caller();
        var input = json(body, Set.of("rulesVersion", "userToken"));
        if (!"v1.0".equals(input.get("rulesVersion"))) throw error(400, "invalid_rules_version");
        String reservationId = uuid(reservation);
        AccessToken proof = userProof(string(input, "userToken"));
        EntityManager em = entityManager();
        em.find(ClientEntity.class, caller.getId(), LockModeType.PESSIMISTIC_WRITE);
        var existing = em.createQuery("from Grant where realmId=:realm and clientId=:client and reservationId=:reservation", Grant.class)
                .setParameter("realm", session.getContext().getRealm().getId()).setParameter("client", caller.getId())
                .setParameter("reservation", reservationId).getResultStream().findFirst();
        if (existing.isPresent()) {
            Grant grant = existing.get();
            if (!grant.issuer.equals(settings.issuer()) || !grant.userSubject.equals(proof.getSubject())) throw error(409, "reservation_conflict");
            return view(grant, 200);
        }
        String playerId = player(string(input, "userToken"));
        Grant grant = new Grant(); grant.id = UUID.randomUUID().toString();
        grant.realmId = session.getContext().getRealm().getId(); grant.clientId = caller.getId();
        grant.serviceSubject = session.users().getServiceAccount(caller).getId();
        grant.issuer = settings.issuer(); grant.reservationId = reservationId; grant.playerId = playerId; grant.userSubject = proof.getSubject();
        grant.createdAt = now(); grant.expiresAt = grant.createdAt + settings.lifetime(); grant.status = "ACTIVE";
        em.persist(grant); em.flush();
        return view(grant, 201);
    }

    @GET @Path("reservations/{reservation}")
    public Response recover(@PathParam("reservation") String reservation) {
        ClientModel client = caller();
        Grant grant = entityManager().createQuery("from Grant where realmId=:realm and clientId=:client and reservationId=:reservation", Grant.class)
                .setParameter("realm", session.getContext().getRealm().getId()).setParameter("client", client.getId())
                .setParameter("reservation", uuid(reservation)).getResultStream().findFirst().orElseThrow(() -> error(404, "not_found"));
        return view(grant, 200);
    }

    @POST @Path("grants/{id}/token") @Consumes(MediaType.APPLICATION_JSON)
    public Response token(@PathParam("id") String id, String body) {
        ClientModel client = caller();
        Grant grant = owned(id, client);
        if (!"ACTIVE".equals(grant.status) || grant.expiresAt <= now()
                || session.users().getUserById(session.getContext().getRealm(), grant.userSubject) == null
                || !session.users().getUserById(session.getContext().getRealm(), grant.userSubject).isEnabled()
                || grant.createdAt < session.getContext().getRealm().getNotBefore() || grant.createdAt < client.getNotBefore()) throw error(403, "delegation_inactive");
        String operation = string(json(body, Set.of("operation")), "operation");
        String target; String scope;
        switch (operation) {
            case "player-snapshot" -> { target = "player-service"; scope = "player:snapshot:write"; }
            case "team-snapshot" -> { target = "collection-service"; scope = "collection:team-snapshot:read"; }
            case "capture-write" -> { target = "collection-service"; scope = "collection:capture:write"; }
            case "capture-read" -> { target = "collection-service"; scope = "collection:capture:read"; }
            case "standing-write" -> { target = "player-service"; scope = "player:standing:write"; }
            case "standing-read" -> { target = "player-service"; scope = "player:standing:read"; }
            default -> throw error(400, "invalid_operation");
        }
        long issued = now(), expires = Math.min(issued + 60, grant.expiresAt);
        if (expires <= issued) throw error(403, "delegation_inactive");
        AccessToken token = new AccessToken(); token.id(UUID.randomUUID().toString());
        token.issuer(settings.issuer()); token.subject(grant.serviceSubject); token.issuedFor(client.getClientId());
        token.type("Bearer"); token.iat(issued); token.exp(expires); token.audience(target, target + "-internal");
        token.setScope(scope); token.setOtherClaims("player_id", grant.playerId);
        token.setOtherClaims("delegation_id", grant.id); token.setOtherClaims("reservation_id", grant.reservationId);
        return response(Map.of("access_token", session.tokens().encode(token), "token_type", "Bearer", "expires_in", expires - issued), 200);
    }

    @DELETE @Path("grants/{id}")
    public Response close(@PathParam("id") String id) {
        Grant grant = owned(id, caller()); grant.status = "CLOSED"; entityManager().flush(); return view(grant, 200);
    }

    private ClientModel caller() {
        if (!settings.enabled()) throw error(404, "not_found");
        if (!"https".equals(session.getContext().getHttpRequest().getUri().getRequestUri().getScheme())) throw error(403, "https_required");
        String authorization = session.getContext().getRequestHeaders().getHeaderString("Authorization");
        if (authorization == null || !authorization.startsWith("Basic ")) throw error(401, "invalid_client");
        var event = new EventBuilder(session.getContext().getRealm(), session, session.getContext().getConnection()).event(EventType.CLIENT_LOGIN);
        ClientModel client = AuthorizeClientUtil.authorizeClient(session, event, Cors.builder()).getClient();
        if (!client.isEnabled() || client.isPublicClient() || !client.isServiceAccountsEnabled()
                || !settings.clientId().equals(client.getClientId()) || session.users().getServiceAccount(client) == null
                || !session.users().getServiceAccount(client).isEnabled()) throw error(403, "invalid_client");
        return client;
    }

    private Grant owned(String id, ClientModel client) {
        Grant grant = entityManager().find(Grant.class, uuid(id), LockModeType.PESSIMISTIC_WRITE);
        if (grant == null || !grant.issuer.equals(settings.issuer()) || !grant.realmId.equals(session.getContext().getRealm().getId())
                || !grant.clientId.equals(client.getId()) || !grant.serviceSubject.equals(session.users().getServiceAccount(client).getId()))
            throw error(404, "not_found");
        return grant;
    }

    private AccessToken userProof(String encoded) {
        try {
            if (encoded.length() > 8192) throw error(401, "invalid_proof");
            var jws = new JWSInput(encoded);
            if (!"RS256".equals(jws.getHeader().getAlgorithm().name())) throw error(401, "invalid_proof");
            var raw = JsonSerialization.mapper.readTree(jws.getContent());
            AccessToken token = session.tokens().decode(encoded, AccessToken.class);
            if (!ProofClaims.valid(token, raw, settings.issuer(), now())) throw error(401, "invalid_proof");
            var realm = session.getContext().getRealm();
            var browser = session.clients().getClientByClientId(realm, "hollow-parley-web");
            UserSessionModel login = token.getSessionId() == null ? null : session.sessions().getUserSession(realm, token.getSessionId());
            if (browser == null || !browser.isEnabled() || login == null || !AuthenticationManager.isSessionValid(realm, login)
                    || login.getState() != UserSessionModel.State.LOGGED_IN || !login.getUser().isEnabled()
                    || !login.getUser().getId().equals(token.getSubject()) || login.getAuthenticatedClientSessionByClient(browser.getId()) == null
                    || token.getIat() < realm.getNotBefore() || token.getIat() < browser.getNotBefore()) throw error(401, "invalid_proof");
            return token;
        } catch (WebApplicationException failure) { throw failure; }
        catch (java.io.IOException | org.keycloak.jose.jws.JWSInputException | RuntimeException failure) { throw error(401, "invalid_proof"); }
    }

    private String player(String bearer) {
        try {
            HttpRequest request = HttpRequest.newBuilder(settings.playerOrigin().resolve("/api/v1/players/me/state"))
                    .timeout(Duration.ofSeconds(10)).header("Authorization", "Bearer " + bearer).header("Accept", "application/json").GET().build();
            var reply = BoundedHttp.send(settings.http(), request, Duration.ofSeconds(10), 32768);
            {
                if (reply.statusCode() == 401 || reply.statusCode() == 403) throw error(401, "invalid_proof");
                if (reply.statusCode() == 404) throw error(404, "player_not_found");
                byte[] bytes = reply.body();
                if (reply.statusCode() != 200 || bytes.length > 32768) throw error(503, "player_unavailable");
                var value = JsonSerialization.mapper.readTree(bytes);
                if (!"READY".equals(value.path("onboardingStatus").asText())
                        || !Set.of("DROVER", "WAYFINDER", "MEDIATOR").contains(value.path("charter").asText())
                        || !"v1.0".equals(value.path("rulesVersion").asText())) throw error(403, "player_not_ready");
                String id = value.path("playerId").asText();
                if (!UUID.fromString(id).toString().equals(id)) throw error(503, "player_unavailable");
                return id;
            }
        } catch (WebApplicationException failure) { throw failure; }
        catch (InterruptedException failure) { Thread.currentThread().interrupt(); throw error(503, "player_unavailable"); }
        catch (java.io.IOException | java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException | RuntimeException failure) { throw error(503, "player_unavailable"); }
    }

    private EntityManager entityManager() { return session.getProvider(JpaConnectionProvider.class).getEntityManager(); }
    private static long now() { return Instant.now().getEpochSecond(); }
    private static String uuid(String value) {
        try { String normalized = UUID.fromString(value).toString(); if (!normalized.equalsIgnoreCase(value)) throw new IllegalArgumentException(); return normalized; }
        catch (RuntimeException failure) { throw error(400, "invalid_identifier"); }
    }
    private static String string(Map<String, Object> input, String key) {
        if (!(input.get(key) instanceof String value) || value.isBlank()) throw error(400, "invalid_request"); return value;
    }
    private static Map<String, Object> json(String body, Set<String> keys) {
        try {
            if (body == null || body.length() > 12288) throw error(400, "invalid_request");
            @SuppressWarnings("unchecked") Map<String, Object> value = JsonSerialization.mapper.readerFor(Map.class).with(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION).readValue(body);
            if (value == null || !value.keySet().equals(keys)) throw error(400, "invalid_request"); return value;
        } catch (WebApplicationException failure) { throw failure; }
        catch (java.io.IOException | RuntimeException failure) { throw error(400, "invalid_request"); }
    }
    private static Response view(Grant grant, int status) {
        return response(Map.of("grantId", grant.id, "reservationId", grant.reservationId, "playerId", grant.playerId,
                "createdAt", grant.createdAt, "expiresAt", grant.expiresAt, "status", "ACTIVE".equals(grant.status) && grant.expiresAt <= now() ? "EXPIRED" : grant.status), status);
    }
    private static Response response(Object body, int status) {
        return Response.status(status).type(MediaType.APPLICATION_JSON_TYPE).header("Cache-Control", "no-store").header("Pragma", "no-cache").entity(body).build();
    }
    private static WebApplicationException error(int status, String code) {
        return new WebApplicationException(response(Map.of("error", code), status));
    }
}
