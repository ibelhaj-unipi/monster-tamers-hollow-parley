package it.unipi.monstertamers.playerservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import it.unipi.monstertamers.encounterservice.EncounterProperties;
import it.unipi.monstertamers.encounterservice.Json;
import it.unipi.monstertamers.encounterservice.client.CaptureCommand;
import it.unipi.monstertamers.encounterservice.client.FileServiceCredentials;
import it.unipi.monstertamers.encounterservice.client.HttpCaptureClient;
import it.unipi.monstertamers.encounterservice.client.HttpTeamSnapshotClient;
import it.unipi.monstertamers.encounterservice.client.RemoteCallException;
import it.unipi.monstertamers.encounterservice.client.TeamSnapshot;
import it.unipi.monstertamers.encounterservice.client.TeamSnapshotRequest;
import it.unipi.monstertamers.playerservice.PlayerCollectionIntegrationTests.Human;

/** Real HTTPS providers and Encounter adapters. Only identity issuance is local to the fixture. */
class CollectionGameplayIT {
    private static final String POLICY = "4d70d8e1170ff9ea387e28a5bbaff52a437f39ff863455e2f641da72f22e6515";
    private static final String TEAMS = "/api/v1/teams";
    private static final String COLLECTION = "/api/v1/collection";
    private final CollectionProviderContractTests provider = new CollectionProviderContractTests();
    private final PlayerCollectionIntegrationTests harness = provider.harness;

    @AfterEach
    void stop() throws Exception {
        provider.stop();
    }

    @Test
    void namedTeamSurvivesStarterReplayAndCaptureWithoutChangingAnotherPlayer() throws Exception {
        provider.start();
        provider.stopProvider();
        provider.launch.environment().putAll(Map.of(
                "COLLECTION_PLAYER_PROFILE_URI", PlayerOnboardingLiveTests.origin(harness.app) + "/api/v1/players/me/state",
                "COLLECTION_TEAM_SNAPSHOT_CALLER_AZP", "encounter-service",
                "COLLECTION_TEAM_SNAPSHOT_CALLER_SUB", "encounter-account"));
        provider.startProvider();

        Human alice = harness.provision();
        Human bob = harness.provision();
        String owner = browser(alice);
        String peer = browser(bob);
        provider.retry(alice.id());
        provider.assertReady(alice);
        JsonNode originalGrant = replay(alice);
        assertThat(read(peer, COLLECTION).path("items").size()).isZero();
        provider.retry(bob.id());
        provider.assertReady(bob);
        JsonNode peerGrant = replay(bob);
        assertThat(peerGrant).isNotEqualTo(originalGrant);
        JsonNode starters = starters(owner);
        JsonNode peerStarters = starters(peer);
        String lead = starters.get(1).path("monsterId").stringValue();
        String second = starters.get(0).path("monsterId").stringValue();
        UUID species = UUID.fromString(starters.get(1).path("species").path("speciesId").stringValue());
        request(peer, "GET", COLLECTION + "/" + lead, null, 404);
        request(owner, "POST", TEAMS, Map.of("name", "Dawn", "monsterIds", List.of(second)), 201);
        var create = Map.of("name", "Moon Guard", "monsterIds", List.of(lead, second));
        JsonNode team = request(owner, "POST", TEAMS, create, 201);
        assertThat(read(owner, TEAMS).path("items").size()).isEqualTo(2);
        UUID teamId = UUID.fromString(team.path("teamId").stringValue());
        String version = Long.toString(team.path("teamVersion").longValue());
        request(owner, "POST", TEAMS, Map.of("name", "moon guard", "monsterIds", List.of(lead)), 409);
        request(peer, "GET", TEAMS + "/" + teamId, null, 404);
        request(peer, "POST", TEAMS, Map.of("name", "Moon Guard",
                "monsterIds", List.of(peerStarters.get(0).path("monsterId").stringValue())), 201);

        var tokenDirectory = Files.createDirectories(provider.temp.resolve("encounter-tokens"));
        Files.writeString(tokenDirectory.resolve(bob.id() + ".jwt"), encounterToken(bob.id()));
        Files.writeString(tokenDirectory.resolve(alice.id() + ".jwt"), encounterToken(alice.id()));
        var remote = new EncounterProperties.Remote(provider.origin, harness.collectionTls.certificate().toString(),
                "", tokenDirectory.toString());
        var properties = new EncounterProperties("v1.0", "v1.0", POLICY, remote, null, null, 120);
        var credentials = new FileServiceCredentials(properties);
        var snapshots = new HttpTeamSnapshotClient(properties, credentials);
        var captures = new HttpCaptureClient(properties, credentials);
        UUID encounter = UUID.randomUUID();
        var admission = new TeamSnapshotRequest(encounter, alice.id(), teamId, version, "v1.0");
        Files.writeString(tokenDirectory.resolve(alice.id() + ".jwt"), encounterToken(bob.id()));
        assertThatThrownBy(() -> snapshots.snapshot(admission))
                .isInstanceOfSatisfying(RemoteCallException.class, error -> assertThat(error.status()).isEqualTo(403));
        Files.writeString(tokenDirectory.resolve(alice.id() + ".jwt"), encounterToken(alice.id()));
        TeamSnapshot frozen = snapshots.snapshot(admission);
        assertThat(frozen.playerId()).isEqualTo(alice.id());
        assertThat(frozen.members()).extracting(TeamSnapshot.Member::bond).containsExactly(1, 1);
        assertThat(frozen.members().getFirst().speciesId()).isEqualTo(species);
        assertThat(frozen.collectionAppliedResultSeq()).isEqualTo("0");
        var updated = request(owner, "PUT", TEAMS + "/" + teamId, Map.of("monsterIds", List.of(second, lead)), 200);
        assertThat(updated.path("teamVersion").longValue()).isGreaterThan(team.path("teamVersion").longValue());
        var stale = new TeamSnapshotRequest(UUID.randomUUID(), alice.id(), teamId, version, "v1.0");
        assertThatThrownBy(() -> snapshots.snapshot(stale))
                .isInstanceOfSatisfying(RemoteCallException.class, error -> assertThat(error.status()).isEqualTo(409));
        var command = new CaptureCommand(alice.id(), encounter, "1", Json.sha256(encounter.toString()),
                "v1.0", POLICY, "ACCORD", 1, species);
        Files.writeString(tokenDirectory.resolve(alice.id() + ".jwt"), encounterToken(bob.id()));
        assertThatThrownBy(() -> captures.put(command))
                .isInstanceOfSatisfying(RemoteCallException.class, error -> assertThat(error.status()).isEqualTo(403));
        Files.writeString(tokenDirectory.resolve(alice.id() + ".jwt"), encounterToken(alice.id()));
        var receipt = captures.put(command);
        assertThat(receipt.playerId()).isEqualTo(alice.id());
        assertThat(receipt.decision()).isEqualTo("DUPLICATE_BOND_INCREASE");
        assertThat(receipt.bondBefore()).isEqualTo(1);
        assertThat(receipt.bondAfter()).isEqualTo(2);
        assertThat(captures.get(encounter, alice.id())).isEqualTo(receipt);

        provider.stopProvider();
        provider.startProvider();
        assertThat(snapshots.snapshot(admission)).isEqualTo(frozen);
        assertThat(captures.put(command)).isEqualTo(receipt);
        assertThat(captures.get(encounter, alice.id())).isEqualTo(receipt);
        var next = snapshots.snapshot(new TeamSnapshotRequest(UUID.randomUUID(), alice.id(), teamId,
                Long.toString(updated.path("teamVersion").longValue()), "v1.0"));
        assertThat(next.collectionAppliedResultSeq()).isEqualTo("1");
        assertThat(next.members().get(1).speciesId()).isEqualTo(species);
        assertThat(next.members()).extracting(TeamSnapshot.Member::bond).containsExactly(1, 2);
        assertThat(replay(alice)).isEqualTo(originalGrant);
        assertThat(replay(bob)).isEqualTo(peerGrant);
        assertThat(read(owner, COLLECTION + "/" + lead).path("bond").intValue()).isEqualTo(2);
        assertThat(read(owner, COLLECTION).path("items").size()).isEqualTo(3);
        assertThat(read(peer, COLLECTION).path("items").values()).containsExactlyInAnyOrderElementsOf(peerStarters.values());
        assertThat(provider.receiptCount(alice.id())).isOne();
        assertThat(provider.receiptCount(bob.id())).isOne();
    }

    private JsonNode starters(String token) throws Exception {
        JsonNode items = read(token, COLLECTION).path("items");
        assertThat(items.size()).isEqualTo(3);
        assertThat(items.values()).extracting(item -> item.path("species").path("name").stringValue())
                .containsExactlyInAnyOrder("Mossgrum", "Quillwick", "Glimmoth");
        for (var item : items) assertThat(item.path("bond").intValue()).isOne();
        return items;
    }

    private JsonNode replay(Human human) throws Exception {
        var response = harness.request(provider.origin, "PUT", "/internal/v1/players/" + human.id() + "/starter-grant",
                harness.serviceToken, human.command(), null);
        assertThat(response.statusCode()).isEqualTo(200);
        return harness.json(response);
    }

    private JsonNode read(String token, String path) throws Exception {
        return request(token, "GET", path, null, 200);
    }

    private JsonNode request(String token, String method, String path, Object body, int expected) throws Exception {
        var response = harness.request(provider.origin, method, path, token,
                body == null ? null : Json.MAPPER.writeValueAsString(body), null);
        assertThat(response.statusCode()).as("%s %s", method, path).isEqualTo(expected);
        return harness.json(response);
    }

    private String browser(Human human) throws Exception {
        return harness.token(SignedJWT.parse(human.token()).getJWTClaimsSet().getSubject(), "hollow-parley-web",
                List.of("player-test", "collection-service"), null);
    }

    private String encounterToken(UUID player) throws Exception {
        var claims = new JWTClaimsSet.Builder().issuer(harness.issuer).subject("encounter-account")
                .audience(List.of("collection-service", "collection-service-internal"))
                .claim("azp", "encounter-service").claim("player_id", player.toString())
                .claim("scope", "collection:team-snapshot:read collection:capture:write collection:capture:read")
                .issueTime(new Date()).expirationTime(new Date(System.currentTimeMillis() + 300_000)).build();
        var token = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(harness.signing.getKeyID()).build(), claims);
        token.sign(new RSASSASigner(harness.signing));
        return token.serialize();
    }
}
