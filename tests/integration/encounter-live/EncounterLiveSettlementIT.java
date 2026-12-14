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
import it.unipi.monstertamers.encounterservice.client.CollectionReceipt;
import it.unipi.monstertamers.encounterservice.client.FileServiceCredentials;
import it.unipi.monstertamers.encounterservice.client.HttpCaptureClient;
import it.unipi.monstertamers.encounterservice.client.HttpPlayerSnapshotClient;
import it.unipi.monstertamers.encounterservice.client.HttpStandingClient;
import it.unipi.monstertamers.encounterservice.client.HttpTeamSnapshotClient;
import it.unipi.monstertamers.encounterservice.client.PlayerSnapshot;
import it.unipi.monstertamers.encounterservice.client.PlayerSnapshotRequest;
import it.unipi.monstertamers.encounterservice.client.ReceiptDigests;
import it.unipi.monstertamers.encounterservice.client.RemoteCallException;
import it.unipi.monstertamers.encounterservice.client.StandingCommand;
import it.unipi.monstertamers.encounterservice.client.StandingReceipt;
import it.unipi.monstertamers.encounterservice.client.TeamSnapshot;
import it.unipi.monstertamers.encounterservice.client.TeamSnapshotRequest;
import it.unipi.monstertamers.encounterservice.rules.Charter;
import it.unipi.monstertamers.playerservice.PlayerCollectionIntegrationTests.Human;

/**
 * Real Player and Collection HTTPS providers with Encounter's player-bound credential adapter and settlement clients.
 * Proves admission snapshots, ordered capture/standing settlement, replay and GET recovery. Does not enable Encounter's
 * settlement worker.
 */
class EncounterLiveSettlementIT {
	private static final String POLICY = "4d70d8e1170ff9ea387e28a5bbaff52a437f39ff863455e2f641da72f22e6515";
	private static final String TEAMS = "/api/v1/teams";
	private static final String COLLECTION = "/api/v1/collection";
	private static final String PLAYER_INTERNAL = "player-service-internal";
	private static final String RECEIPT_AZP = "player-service";
	private static final String RECEIPT_SUB = "player-receipt-account";

	private final CollectionProviderContractTests provider = new CollectionProviderContractTests();
	private final PlayerCollectionIntegrationTests harness = provider.harness;

	@AfterEach
	void stop() throws Exception {
		provider.stop();
	}

	@Test
	void admissionAndSettlementCompleteWithConsistentCollectionAndPlayerReceipts() throws Exception {
		provider.start();
		provider.stopProvider();
		provider.launch.environment().putAll(Map.of(
				"COLLECTION_PLAYER_PROFILE_URI", PlayerOnboardingLiveTests.origin(harness.app) + "/api/v1/players/me/state",
				"COLLECTION_TEAM_SNAPSHOT_CALLER_AZP", "encounter-service",
				"COLLECTION_TEAM_SNAPSHOT_CALLER_SUB", "encounter-account",
				"COLLECTION_RECEIPT_CALLER_AZP", RECEIPT_AZP,
				"COLLECTION_RECEIPT_CALLER_SUB", RECEIPT_SUB,
				"COLLECTION_POLICY_DIGEST", POLICY));
		provider.startProvider();

		PathTokens tokens = preparePlayerBoundTokens();
		enablePlayerRewards(tokens.receiptTokenFile());

		Human alice = harness.provision();
		Human bob = harness.provision();
		String owner = browser(alice);
		provider.retry(alice.id());
		provider.assertReady(alice);
		provider.retry(bob.id());
		provider.assertReady(bob);

		JsonNode starters = starters(owner);
		String lead = starters.get(1).path("monsterId").stringValue();
		String second = starters.get(0).path("monsterId").stringValue();
		UUID species = UUID.fromString(starters.get(1).path("species").path("speciesId").stringValue());
		JsonNode team = request(owner, "POST", TEAMS,
				Map.of("name", "Live Guard", "monsterIds", List.of(lead, second)), 201);
		UUID teamId = UUID.fromString(team.path("teamId").stringValue());
		String teamVersion = Long.toString(team.path("teamVersion").longValue());

		writePlayerTokens(tokens, alice.id(), bob.id());
		var collectionRemote = new EncounterProperties.Remote(provider.origin,
				harness.collectionTls.certificate().toString(), "", tokens.collectionDirectory().toString());
		var playerRemote = new EncounterProperties.Remote(PlayerOnboardingLiveTests.origin(harness.app),
				harness.playerTls.certificate().toString(), "", tokens.playerDirectory().toString());
		var properties = new EncounterProperties("v1.0", "v1.0", POLICY, collectionRemote, playerRemote,
				new EncounterProperties.Settlement(false, 5000, 10), 120);
		assertThat(properties.settlement().workerEnabled()).isFalse();
		var credentials = new FileServiceCredentials(properties);
		var teamSnapshots = new HttpTeamSnapshotClient(properties, credentials);
		var playerSnapshots = new HttpPlayerSnapshotClient(properties, credentials);
		var captures = new HttpCaptureClient(properties, credentials);
		var standing = new HttpStandingClient(properties, credentials);

		UUID encounter = UUID.randomUUID();
		PlayerSnapshot playerSnap = playerSnapshots.snapshot(new PlayerSnapshotRequest(encounter, alice.id(), 1, "v1.0"));
		assertThat(playerSnap.playerId()).isEqualTo(alice.id());
		assertThat(playerSnap.charter()).isEqualTo(Charter.MEDIATOR);
		assertThat(playerSnap.rank()).isEqualTo(1);
		assertThat(playerSnap.playerAppliedResultSeq()).isEqualTo("0");
		assertThat(playerSnapshots.snapshot(new PlayerSnapshotRequest(encounter, alice.id(), 1, "v1.0")))
				.isEqualTo(playerSnap);

		Files.writeString(tokens.playerDirectory().resolve(alice.id() + ".jwt"), playerToken(bob.id()));
		assertThatThrownBy(() -> playerSnapshots.snapshot(new PlayerSnapshotRequest(UUID.randomUUID(), alice.id(), 1, "v1.0")))
				.isInstanceOfSatisfying(RemoteCallException.class, error -> assertThat(error.status()).isEqualTo(403));
		writePlayerTokens(tokens, alice.id(), bob.id());

		TeamSnapshot teamSnap = teamSnapshots.snapshot(
				new TeamSnapshotRequest(encounter, alice.id(), teamId, teamVersion, "v1.0"));
		assertThat(teamSnap.playerId()).isEqualTo(alice.id());
		assertThat(teamSnap.members()).hasSize(2);
		assertThat(teamSnap.members().getFirst().speciesId()).isEqualTo(species);
		assertThat(teamSnap.collectionAppliedResultSeq()).isEqualTo("0");

		UUID ahead = UUID.randomUUID();
		var early = new CaptureCommand(alice.id(), ahead, "2", Json.sha256(ahead.toString()), "v1.0", POLICY, "ACCORD",
				1, species);
		assertThatThrownBy(() -> captures.put(early))
				.isInstanceOfSatisfying(RemoteCallException.class, error -> {
					assertThat(error.status()).isEqualTo(409);
					assertThat(error.code()).isEqualTo("SEQUENCE_GAP");
					assertThat(error.retryable()).isTrue();
				});

		var command = new CaptureCommand(alice.id(), encounter, "1", Json.sha256(encounter.toString()), "v1.0", POLICY,
				"ACCORD", 1, species);
		CollectionReceipt collectionReceipt = captures.put(command);
		assertThat(collectionReceipt.playerId()).isEqualTo(alice.id());
		assertThat(collectionReceipt.resultSeq()).isEqualTo("1");
		assertThat(captures.get(encounter, alice.id())).isEqualTo(collectionReceipt);
		assertThat(captures.put(command)).isEqualTo(collectionReceipt);

		String digest = ReceiptDigests.collectionReceipt(collectionReceipt);
		var standingCommand = new StandingCommand(alice.id(), encounter, "1", command.resultDigest(), "v1.0", POLICY,
				"ACCORD", 1, species, collectionReceipt.receiptId(), digest);
		StandingReceipt standingReceipt = standing.put(standingCommand);
		assertThat(standingReceipt.playerId()).isEqualTo(alice.id());
		assertThat(standingReceipt.collectionReceiptId()).isEqualTo(collectionReceipt.receiptId());
		assertThat(standingReceipt.collectionReceiptDigest()).isEqualTo(digest);
		assertThat(standingReceipt.resultSeq()).isEqualTo("1");
		assertThat(standing.get(encounter, alice.id())).isEqualTo(standingReceipt);
		assertThat(standing.put(standingCommand)).isEqualTo(standingReceipt);

		provider.stopProvider();
		provider.startProvider();
		assertThat(teamSnapshots.snapshot(new TeamSnapshotRequest(encounter, alice.id(), teamId, teamVersion, "v1.0")))
				.isEqualTo(teamSnap);
		assertThat(captures.get(encounter, alice.id())).isEqualTo(collectionReceipt);
		assertThat(standing.get(encounter, alice.id())).isEqualTo(standingReceipt);

		CollectionReceipt secondCapture = captures.put(new CaptureCommand(alice.id(), ahead, "2",
				Json.sha256(ahead.toString()), "v1.0", POLICY, "ACCORD", 1, species));
		assertThat(secondCapture.resultSeq()).isEqualTo("2");
		StandingReceipt secondStanding = standing.put(new StandingCommand(alice.id(), ahead, "2",
				Json.sha256(ahead.toString()), "v1.0", POLICY, "ACCORD", 1, species, secondCapture.receiptId(),
				ReceiptDigests.collectionReceipt(secondCapture)));
		assertThat(secondStanding.resultSeq()).isEqualTo("2");
		assertThat(secondStanding.standingBefore()).isEqualTo(standingReceipt.standingAfter());
	}

	private record PathTokens(java.nio.file.Path collectionDirectory, java.nio.file.Path playerDirectory,
			java.nio.file.Path receiptTokenFile) {
	}

	private PathTokens preparePlayerBoundTokens() throws Exception {
		var collectionDirectory = Files.createDirectories(provider.temp.resolve("encounter-collection-tokens"));
		var playerDirectory = Files.createDirectories(provider.temp.resolve("encounter-player-tokens"));
		var receiptTokenFile = provider.temp.resolve("player-receipt.jwt");
		Files.writeString(receiptTokenFile, receiptToken());
		return new PathTokens(collectionDirectory, playerDirectory, receiptTokenFile);
	}

	private void writePlayerTokens(PathTokens tokens, UUID alice, UUID bob) throws Exception {
		Files.writeString(tokens.collectionDirectory().resolve(alice + ".jwt"), collectionToken(alice));
		Files.writeString(tokens.collectionDirectory().resolve(bob + ".jwt"), collectionToken(bob));
		Files.writeString(tokens.playerDirectory().resolve(alice + ".jwt"), playerToken(alice));
		Files.writeString(tokens.playerDirectory().resolve(bob + ".jwt"), playerToken(bob));
	}

	private void enablePlayerRewards(java.nio.file.Path receiptTokenFile) {
		harness.config.put("player.rewards.rules-version", "v1.0");
		harness.config.put("player.rewards.policy-digest", POLICY);
		harness.config.put("player.rewards.internal-audience", PLAYER_INTERNAL);
		harness.config.put("player.rewards.encounter-client-id", "encounter-service");
		harness.config.put("player.rewards.encounter-subject", "encounter-account");
		harness.config.put("player.rewards.collection-origin", provider.origin);
		harness.config.put("player.rewards.collection-token-file", receiptTokenFile.toString());
		harness.config.put("player.rewards.collection-certificate",
				harness.collectionTls.certificate().toString());
		harness.restartPlayer();
	}

	private JsonNode starters(String token) throws Exception {
		JsonNode items = request(token, "GET", COLLECTION, null, 200).path("items");
		assertThat(items.size()).isEqualTo(3);
		return items;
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

	private String collectionToken(UUID player) throws Exception {
		return signed("encounter-account", "encounter-service",
				List.of("collection-service", "collection-service-internal"),
				"collection:team-snapshot:read collection:capture:write collection:capture:read", player);
	}

	private String playerToken(UUID player) throws Exception {
		return signed("encounter-account", "encounter-service", List.of("player-test", PLAYER_INTERNAL),
				"player:snapshot:write player:standing:write player:standing:read", player);
	}

	private String receiptToken() throws Exception {
		return signed(RECEIPT_SUB, RECEIPT_AZP, List.of("collection-service", "collection-service-internal"),
				"collection:capture:read", null);
	}

	private String signed(String subject, String azp, List<String> audiences, String scope, UUID player)
			throws Exception {
		var claims = new JWTClaimsSet.Builder().issuer(harness.issuer).subject(subject).audience(audiences)
				.claim("azp", azp).claim("scope", scope).issueTime(new Date())
				.expirationTime(new Date(System.currentTimeMillis() + 300_000));
		if (player != null) {
			claims.claim("player_id", player.toString());
		}
		var token = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(harness.signing.getKeyID()).build(),
				claims.build());
		token.sign(new RSASSASigner(harness.signing));
		return token.serialize();
	}
}
