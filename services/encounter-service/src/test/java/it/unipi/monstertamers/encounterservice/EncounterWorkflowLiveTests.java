package it.unipi.monstertamers.encounterservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import javax.net.ssl.SSLHandshakeException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

@EnabledIfSystemProperty(named = "encounter.workflow.live", matches = "true")
class EncounterWorkflowLiveTests {

    @TempDir Path directory;
    record Player(UUID id, String token, JsonNode team) { }

    @Test
    void realEngineAndWorkerRecoverTwoPlayersAcrossProcessRestartWithoutDuplicateEffects() throws Exception {
        try (var fixture = new WorkflowFixture(directory)) {
            fixture.start();
            databaseIsolation(fixture);
            Player alice = provision(fixture, "alice"), bob = provision(fixture, "bob");
            fixture.serviceTokens(alice.id()); fixture.serviceTokens(bob.id());
            fixture.request("encounter", "GET", "/api/v1/sightings/me", alice.token(), null, null, 404);
            JsonNode admitted = admit(fixture, alice, "first-a");
            JsonNode other = admit(fixture, bob, "first-b");
            String encounter = admitted.path("encounterId").stringValue();
            JsonNode before = detail(fixture, alice, encounter);
            assertThat(before.path("outcome").stringValue()).isEqualTo("ACCORD");
            assertThat(before.path("resultSeq").stringValue()).isEqualTo("1");
            assertThat(before.path("effectsStatus").stringValue()).isEqualTo("PENDING");
            String facts = fixture.scalar("encounter", "SELECT details::text FROM encounter_service.encounters WHERE encounter_id='" + encounter + "'");
            fixture.request("encounter", "GET", "/api/v1/encounters/" + encounter, bob.token(), null, null, 404);
            fixture.request("encounter", "GET", "/api/v1/encounter-operations/" + admitted.path("operationId").stringValue(), bob.token(), null, null, 404);
            assertThat(fixture.scalar("encounter", "SELECT count(*) FROM encounter_service.encounters")).isEqualTo("2");

            fixture.stopApplication("player");
            fixture.stopApplication("encounter");
            fixture.environments.get("encounter").put("ENCOUNTER_SETTLEMENT_WORKER_ENABLED", "true");
            fixture.startApplication("encounter");
            await(() -> Long.parseLong(fixture.scalar("collection", "SELECT count(*) FROM collection_service.capture_receipt")) >= 1
                    && Long.parseLong(fixture.scalar("encounter", "SELECT count(*) FROM encounter_service.settlement_intents "
                    + "WHERE collection_receipt IS NOT NULL AND standing_receipt IS NULL AND attempts > 0 "
                    + "AND lease_id IS NULL AND last_error_code = 'DEPENDENCY_UNAVAILABLE'")) >= 1);
            assertThat(fixture.scalar("player", "SELECT count(*) FROM player_service.standing_receipts")).isEqualTo("0");
            fixture.stopApplication("encounter");
            fixture.startApplication("player");
            fixture.serviceTokens(alice.id()); fixture.serviceTokens(bob.id());
            fixture.startApplication("encounter");
            await(() -> detail(fixture, alice, encounter).path("effectsStatus").stringValue().equals("RECONCILED")
                    && detail(fixture, bob, other.path("encounterId").stringValue()).path("effectsStatus").stringValue().equals("RECONCILED"));
            assertThat(fixture.scalar("encounter", "SELECT details::text FROM encounter_service.encounters WHERE encounter_id='" + encounter + "'"))
                    .isEqualTo(facts);
            assertThat(detail(fixture, alice, encounter).path("resultDigest")).isEqualTo(before.path("resultDigest"));
            assertThat(state(fixture, alice).path("standing").stringValue()).isEqualTo("10");
            assertThat(state(fixture, bob).path("standing").stringValue()).isEqualTo("10");
            assertThat(fixture.scalar("collection", "SELECT count(*) FROM collection_service.capture_receipt")).isEqualTo("2");
            assertThat(fixture.scalar("player", "SELECT count(*) FROM player_service.standing_receipts")).isEqualTo("2");

            JsonNode next = admit(fixture, alice, "second-a");
            String nextId = next.path("encounterId").stringValue();
            await(() -> detail(fixture, alice, nextId).path("effectsStatus").stringValue().equals("RECONCILED"));
            assertThat(detail(fixture, alice, nextId).path("resultSeq").stringValue()).isEqualTo("2");
            assertThat(state(fixture, alice).path("standing").stringValue()).isEqualTo("20");
            assertThat(state(fixture, bob).path("standing").stringValue()).isEqualTo("10");
            assertThat(fixture.scalar("player", "SELECT count(*) FROM player_service.standing_receipts")).isEqualTo("3");
            assertThat(fixture.scalar("collection", "SELECT count(*) FROM collection_service.capture_receipt")).isEqualTo("3");
            JsonNode third = admit(fixture, alice, "third-a");
            await(() -> detail(fixture, alice, third.path("encounterId").stringValue()).path("effectsStatus").stringValue().equals("RECONCILED"));
            assertThat(state(fixture, alice).path("standing").stringValue()).isEqualTo("30");
            assertThat(state(fixture, alice).path("rank").intValue()).isEqualTo(2);
            assertThat(state(fixture, bob).path("standing").stringValue()).isEqualTo("10");
            assertThat(fixture.scalar("player", "SELECT count(*) FROM player_service.standing_receipts")).isEqualTo("4");
            assertThat(fixture.scalar("collection", "SELECT count(*) FROM collection_service.capture_receipt")).isEqualTo("4");
            assertThat(fixture.recoveredCaptures).hasSize(4);
            assertThat(fixture.recoveredStanding).hasSize(4);
            assertThatThrownBy(() -> HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create(fixture.origin("collection")
                    + "/api/v1/health")).GET().build(), HttpResponse.BodyHandlers.discarding())).isInstanceOf(SSLHandshakeException.class);
        }
    }

    private Player provision(WorkflowFixture fixture, String subject) throws Exception {
        String token = fixture.token("workflow-" + subject, "hollow-parley-web",
                List.of("player-service", "collection-service", "encounter-service"), "", null);
        fixture.request("player", "GET", "/api/v1/players/me/state", token, null, null, 404);
        JsonNode profile = fixture.request("player", "POST", "/api/v1/players/me", token, Map.of(), null, 201);
        UUID id = UUID.fromString(profile.path("playerId").stringValue());
        fixture.request("player", "PUT", "/api/v1/players/me/charter", token, Map.of("charter", "MEDIATOR"), null, 201);
        fixture.request("player", "POST", "/api/v1/players/me/onboarding", token, Map.of("rulesVersion", "v1.0"), "onboarding-" + subject, 202);
        await(() -> fixture.request("player", "GET", "/api/v1/players/me/state", token, null, null, 200)
                .path("onboardingStatus").stringValue().equals("READY"));
        JsonNode items = fixture.request("collection", "GET", "/api/v1/collection", token, null, null, 200).path("items");
        assertThat(items.size()).isEqualTo(3);
        var ids = new ArrayList<String>();
        for (String species : List.of("Mossgrum", "Quillwick", "Glimmoth")) {
            for (JsonNode item : items) {
                if (species.equals(item.path("species").path("name").stringValue())) {
                    assertThat(item.path("bond").intValue()).isEqualTo(1);
                    ids.add(item.path("monsterId").stringValue());
                }
            }
        }
        assertThat(ids).hasSize(3);
        JsonNode team = fixture.request("collection", "POST", "/api/v1/teams", token,
                Map.of("name", "Workflow " + subject, "monsterIds", ids), null, 201);
        return new Player(id, token, team);
    }

    private JsonNode admit(WorkflowFixture fixture, Player player, String key) throws Exception {
        JsonNode sighting = fixture.request("encounter", "POST", "/api/v1/sightings/me", player.token(),
                Map.of("tier", 1, "rulesVersion", "v1.0"), "sighting-" + key, 201);
        JsonNode team = fixture.request("collection", "GET", "/api/v1/teams/" + player.team().path("teamId").stringValue(),
                player.token(), null, null, 200);
        var body = Map.of("sightingId", sighting.path("sightingId").stringValue(), "expectedSightingVersion", sighting.path("sightingVersion").intValue(),
                "teamId", team.path("teamId").stringValue(), "expectedTeamVersion", Long.toString(team.path("teamVersion").longValue()), "rulesVersion", "v1.0");
        JsonNode operation = fixture.request("encounter", "POST", "/api/v1/encounters", player.token(), body, key, 202);
        assertThat(operation.path("status").stringValue()).isIn("RESULT_RECORDED", "RECONCILED");
        var races = new ArrayList<CompletableFuture<JsonNode>>();
        for (int i = 0; i < 2; i++) races.add(CompletableFuture.supplyAsync(() -> {
            try { return fixture.request("encounter", "POST", "/api/v1/encounters", player.token(), body, key, 202); }
            catch (Exception error) { throw new IllegalStateException(error); }
        }));
        for (var race : races) assertThat(race.get().path("encounterId")).isEqualTo(operation.path("encounterId"));
        return operation;
    }

    private JsonNode state(WorkflowFixture fixture, Player player) throws Exception {
        return fixture.request("player", "GET", "/api/v1/players/me/state", player.token(), null, null, 200);
    }
    private JsonNode detail(WorkflowFixture fixture, Player player, String encounter) throws Exception {
        return fixture.request("encounter", "GET", "/api/v1/encounters/" + encounter, player.token(), null, null, 200);
    }
    private void databaseIsolation(WorkflowFixture fixture) throws Exception {
        for (var db : fixture.databases.values()) {
            try (var connection = DriverManager.getConnection(fixture.url(db), db.runtime(), db.runtimePassword());
                 var statement = connection.createStatement()) {
                assertThatThrownBy(() -> statement.execute("CREATE TABLE " + db.service() + "_service.unexpected_table(id integer)"))
                        .isInstanceOf(java.sql.SQLException.class);
            }
            for (var other : fixture.databases.values()) {
                if (other.equals(db)) continue;
                assertThatThrownBy(() -> DriverManager.getConnection(fixture.url(other), db.runtime(), db.runtimePassword()))
                        .isInstanceOf(java.sql.SQLException.class);
            }
        }
    }
    @FunctionalInterface interface Check { boolean ready() throws Exception; }
    private static void await(Check check) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(90).toNanos();
        while (!check.ready()) {
            assertThat(System.nanoTime()).as("Workflow condition timed out").isLessThan(deadline);
            Thread.sleep(250);
        }
    }
}
