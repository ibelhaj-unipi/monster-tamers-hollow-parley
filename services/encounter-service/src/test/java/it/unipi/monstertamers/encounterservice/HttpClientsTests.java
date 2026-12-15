package it.unipi.monstertamers.encounterservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

import it.unipi.monstertamers.encounterservice.client.CaptureCommand;
import it.unipi.monstertamers.encounterservice.client.HttpCaptureClient;
import it.unipi.monstertamers.encounterservice.client.HttpPlayerDirectory;
import it.unipi.monstertamers.encounterservice.client.HttpPlayerSnapshotClient;
import it.unipi.monstertamers.encounterservice.client.HttpStandingClient;
import it.unipi.monstertamers.encounterservice.client.HttpTeamSnapshotClient;
import it.unipi.monstertamers.encounterservice.client.PlayerSnapshotRequest;
import it.unipi.monstertamers.encounterservice.client.RemoteCallException;
import it.unipi.monstertamers.encounterservice.client.StandingCommand;
import it.unipi.monstertamers.encounterservice.client.TeamSnapshotRequest;
import it.unipi.monstertamers.encounterservice.rules.Charter;
import tools.jackson.databind.JsonNode;

/** The HTTP clients against local stand-ins for the (partly unimplemented) Collection and Player contracts. */
class HttpClientsTests {

	private record Seen(String method, String path, String authorization, String idempotencyKey, JsonNode body) {
	}

	private static final String DIGEST = "a".repeat(64);
	private static final UUID PLAYER = UUID.fromString("00000000-0000-4000-8000-0000000000aa");
	private static final UUID ENCOUNTER = UUID.fromString("00000000-0000-4000-8000-0000000000cc");
	private static final UUID SPECIES = UUID.fromString("10000000-0000-4000-8000-000000000004");
	private static final UUID RECEIPT = UUID.fromString("00000000-0000-4000-8000-0000000000ee");

	private HttpServer server;
	private final List<Seen> seen = new CopyOnWriteArrayList<>();
	private volatile int status = 200;
	private volatile String response = "{}";

	@BeforeEach
	void start() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", exchange -> {
			byte[] bytes = exchange.getRequestBody().readAllBytes();
			seen.add(new Seen(exchange.getRequestMethod(), exchange.getRequestURI().getPath(),
					exchange.getRequestHeaders().getFirst("Authorization"),
					exchange.getRequestHeaders().getFirst("Idempotency-Key"),
					bytes.length == 0 ? null : Json.MAPPER.readTree(bytes)));
			byte[] payload = response.getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().set("Content-Type", "application/json");
			exchange.sendResponseHeaders(status, payload.length);
			try (var output = exchange.getResponseBody()) {
				output.write(payload);
			}
		});
		server.start();
	}

	@AfterEach
	void stop() {
		server.stop(0);
	}

	private String origin() {
		return "http://127.0.0.1:" + server.getAddress().getPort();
	}

	private EncounterProperties properties(String origin) {
		var remote = new EncounterProperties.Remote(origin, "", "", "");
		return new EncounterProperties("v1.0", "v1.0", DIGEST, remote, remote,
				new EncounterProperties.Settlement(false, 5000, 10), 120);
	}

	private static final it.unipi.monstertamers.encounterservice.client.ServiceCredentials TOKENS = (target, player) -> "service-" + target + "-" + player;

	@Test
	void standingClientSendsExactlyPlayersStandingCommandFields() {
		response = """
				{"receiptId":"00000000-0000-4000-8000-0000000000ee","playerId":"00000000-0000-4000-8000-0000000000aa",
				 "encounterId":"00000000-0000-4000-8000-0000000000cc","resultSeq":"4","resultDigest":"%s",
				 "collectionReceiptId":"00000000-0000-4000-8000-0000000000ef","collectionReceiptDigest":"%s",
				 "entitlementId":"00000000-0000-4000-8000-0000000000f0","baseStanding":"10","bonusStanding":"5",
				 "totalStanding":"15","standingBefore":"30","standingAfter":"45","rankAfter":2,
				 "progressionVersion":"00000000-0000-4000-8000-0000000000f1","committedAt":"2026-12-08T00:00:00Z"}"""
			.formatted(DIGEST, "b".repeat(64));
		status = 201;
		var client = new HttpStandingClient(properties(origin()), TOKENS);
		var command = new StandingCommand(PLAYER, ENCOUNTER, "4", DIGEST, "v1.0", "c".repeat(64), "ACCORD", 1, SPECIES,
				UUID.fromString("00000000-0000-4000-8000-0000000000ef"), "b".repeat(64));

		var receipt = client.put(command);

		Seen request = seen.get(0);
		assertThat(request.method()).isEqualTo("PUT");
		assertThat(request.path()).isEqualTo("/internal/v1/encounter-standing/" + ENCOUNTER);
		assertThat(request.authorization()).isEqualTo("Bearer service-player-" + PLAYER);
		assertThat(request.body().propertyNames()).containsExactlyInAnyOrder("playerId", "encounterId", "resultSeq",
				"resultDigest", "rulesVersion", "policyDigest", "outcome", "tier", "speciesId", "collectionReceiptId",
				"collectionReceiptDigest");
		assertThat(request.body().path("resultSeq").stringValue()).isEqualTo("4");
		assertThat(request.body().path("tier").intValue()).isEqualTo(1);
		assertThat(request.body().path("outcome").stringValue()).isEqualTo("ACCORD");
		assertThat(receipt.totalStanding()).isEqualTo("15");
		assertThat(receipt.rankAfter()).isEqualTo(2);
		assertThat(receipt.receiptId()).isEqualTo(RECEIPT);
	}

	@Test
	void captureClientPutsAndGetsTheCollectionCapturePath() {
		response = """
				{"receiptId":"00000000-0000-4000-8000-0000000000ee","playerId":"00000000-0000-4000-8000-0000000000aa",
				 "encounterId":"00000000-0000-4000-8000-0000000000cc","resultSeq":"1","resultDigest":"%s",
				 "rulesVersion":"v1.0","policyDigest":"%s","outcome":"ACCORD","tier":1,
				 "speciesId":"10000000-0000-4000-8000-000000000004","decision":"NEW_SPECIES","bondBefore":null,
				 "bondAfter":1,"bonusEntitlement":{"entitlementId":"00000000-0000-4000-8000-0000000000f0",
				 "kind":"NONE","standingAmount":"0"},"collectionVersion":"cv1","committedAt":"2026-12-08T00:00:00Z"}"""
			.formatted(DIGEST, "c".repeat(64));
		status = 201;
		var client = new HttpCaptureClient(properties(origin()), TOKENS);

		var receipt = client.put(new CaptureCommand(PLAYER, ENCOUNTER, "1", DIGEST, "v1.0", "c".repeat(64), "ACCORD", 1,
				SPECIES));

		assertThat(seen.get(0).path()).isEqualTo("/internal/v1/encounter-captures/" + ENCOUNTER);
		assertThat(seen.get(0).method()).isEqualTo("PUT");
		assertThat(seen.get(0).authorization()).isEqualTo("Bearer service-collection-" + PLAYER);
		assertThat(seen.get(0).body().propertyNames()).containsExactlyInAnyOrder("playerId", "encounterId", "resultSeq",
				"resultDigest", "rulesVersion", "policyDigest", "outcome", "tier", "speciesId");
		assertThat(receipt.bondBefore()).isNull();
		assertThat(receipt.bondAfter()).isEqualTo(1);
		assertThat(receipt.bonusEntitlement().kind()).isEqualTo("NONE");

		status = 200;
		assertThat(client.get(ENCOUNTER, PLAYER).receiptId()).isEqualTo(RECEIPT);
		assertThat(seen.get(1).method()).isEqualTo("GET");
		assertThat(seen.get(1).path()).isEqualTo("/internal/v1/encounter-captures/" + ENCOUNTER);
		assertThat(seen.get(1).body()).isNull();
	}

	@Test
	void standingClientGetsTheStoredReceiptForRecovery() {
		response = """
				{"receiptId":"00000000-0000-4000-8000-0000000000ee","playerId":"00000000-0000-4000-8000-0000000000aa",
				 "encounterId":"00000000-0000-4000-8000-0000000000cc","resultSeq":"4","resultDigest":"%s",
				 "collectionReceiptId":"00000000-0000-4000-8000-0000000000ef","collectionReceiptDigest":"%s",
				 "entitlementId":"00000000-0000-4000-8000-0000000000f0","baseStanding":"10","bonusStanding":"5",
				 "totalStanding":"15","standingBefore":"30","standingAfter":"45","rankAfter":2,
				 "progressionVersion":"00000000-0000-4000-8000-0000000000f1","committedAt":"2026-12-08T00:00:00Z"}"""
			.formatted(DIGEST, "b".repeat(64));
		status = 200;
		var receipt = new HttpStandingClient(properties(origin()), TOKENS).get(ENCOUNTER, PLAYER);
		assertThat(seen.get(0).method()).isEqualTo("GET");
		assertThat(seen.get(0).path()).isEqualTo("/internal/v1/encounter-standing/" + ENCOUNTER);
		assertThat(seen.get(0).authorization()).isEqualTo("Bearer service-player-" + PLAYER);
		assertThat(receipt.receiptId()).isEqualTo(RECEIPT);
		assertThat(receipt.standingAfter()).isEqualTo("45");
	}

	@Test
	void snapshotClientsPostTheProposedInternalPathsWithStableIdempotencyKeys() {
		response = """
				{"snapshotId":"00000000-0000-4000-8000-0000000000e1","encounterId":"00000000-0000-4000-8000-0000000000cc",
				 "teamId":"70000000-0000-4000-8000-000000000001",
				 "playerId":"00000000-0000-4000-8000-0000000000aa","teamVersion":"1","rulesVersion":"v1.0",
				 "contentVersion":"v1.0","collectionAppliedResultSeq":"0","members":[{"speciesId":"10000000-0000-4000-8000-000000000001",
				 "speciesVersion":"s1","baseAttributes":{"force":6,"cunning":2,"empathy":4},"bond":1,"habitat":"MARSH",
				 "trait":"STEADFAST","rarity":"COMMON","entryVersion":"e1"}]}""";
		status = 201;
		var team = new HttpTeamSnapshotClient(properties(origin()), TOKENS)
			.snapshot(new TeamSnapshotRequest(ENCOUNTER, PLAYER,
					UUID.fromString("70000000-0000-4000-8000-000000000001"), "1", "v1.0"));
		assertThat(seen.get(0).path()).isEqualTo("/internal/v1/team-snapshots");
		assertThat(seen.get(0).idempotencyKey()).isEqualTo("team-snapshot:" + ENCOUNTER);
		assertThat(seen.get(0).body().propertyNames()).containsExactlyInAnyOrder("encounterId", "playerId",
				"teamId", "expectedTeamVersion", "rulesVersion");
		assertThat(team.members()).hasSize(1);
		assertThat(team.members().get(0).baseAttributes().force()).isEqualTo(6);

		response = """
				{"snapshotId":"00000000-0000-4000-8000-0000000000e2","encounterId":"00000000-0000-4000-8000-0000000000cc",
				 "playerId":"00000000-0000-4000-8000-0000000000aa","tier":1,"charter":"DROVER","charterVersion":"c1",
				 "standing":"0","rank":1,"progressionVersion":"p1","playerAppliedResultSeq":"0","rulesVersion":"v1.0"}""";
		var player = new HttpPlayerSnapshotClient(properties(origin()), TOKENS)
			.snapshot(new PlayerSnapshotRequest(ENCOUNTER, PLAYER, 1, "v1.0"));
		assertThat(seen.get(1).path()).isEqualTo("/internal/v1/player-snapshots");
		assertThat(seen.get(1).idempotencyKey()).isEqualTo("player-snapshot:" + ENCOUNTER);
		assertThat(player.charter()).isEqualTo(Charter.DROVER);
	}

	@Test
	void playerDirectoryForwardsTheUserAuthorizationAndToleratesCurrentPlayerState() {
		response = "{\"playerId\":\"00000000-0000-4000-8000-0000000000aa\",\"charter\":null,\"standing\":\"30\",\"rank\":2,"
				+ "\"onboardingStatus\":\"READY\",\"rulesVersion\":\"v1.0\",\"unknownFutureField\":true}";
		var state = new HttpPlayerDirectory(properties(origin())).state("Bearer user-token");
		assertThat(seen.get(0).method()).isEqualTo("GET");
		assertThat(seen.get(0).path()).isEqualTo("/api/v1/players/me/state");
		assertThat(seen.get(0).authorization()).isEqualTo("Bearer user-token");
		assertThat(state.playerId()).isEqualTo(PLAYER);
		assertThat(state.rank()).isEqualTo(2);
		assertThat(state.standing()).isEqualTo("30");
		assertThat(state.charter()).isNull();
	}

	@Test
	void remoteFailuresKeepStatusCodeAndRetryability() {
		var client = new HttpStandingClient(properties(origin()), TOKENS);
		var command = new StandingCommand(PLAYER, ENCOUNTER, "4", DIGEST, "v1.0", "c".repeat(64), "ACCORD", 1, SPECIES,
				RECEIPT, "b".repeat(64));
		status = 409;
		response = "{\"code\":\"SEQUENCE_GAP\",\"message\":\"gap\",\"retryable\":true,\"correlationId\":\"x\"}";
		assertThatThrownBy(() -> client.put(command)).isInstanceOfSatisfying(RemoteCallException.class, error -> {
			assertThat(error.status()).isEqualTo(409);
			assertThat(error.code()).isEqualTo("SEQUENCE_GAP");
			assertThat(error.retryable()).isTrue();
		});
		status = 503;
		response = "";
		assertThatThrownBy(() -> client.put(command)).isInstanceOfSatisfying(RemoteCallException.class, error -> {
			assertThat(error.code()).isEqualTo("DEPENDENCY_UNAVAILABLE");
			assertThat(error.retryable()).isTrue();
		});
		status = 200;
		response = "{\"unexpected\":true}";
		assertThatThrownBy(() -> client.put(command)).isInstanceOfSatisfying(RemoteCallException.class,
				error -> assertThat(error.retryable()).isTrue());
	}

	@Test
	void unconfiguredOriginIsATechnicalFailureNotAResult() {
		var unconfigured = properties("");
		assertThatThrownBy(() -> new HttpCaptureClient(unconfigured, TOKENS).put(new CaptureCommand(PLAYER, ENCOUNTER,
				"1", DIGEST, "v1.0", DIGEST, "ACCORD", 1, SPECIES))).isInstanceOfSatisfying(RemoteCallException.class,
						error -> assertThat(error.code()).isEqualTo("DEPENDENCY_UNAVAILABLE"));
		assertThatThrownBy(() -> new HttpPlayerDirectory(unconfigured).state("Bearer x"))
			.isInstanceOf(RemoteCallException.class);
		assertThatThrownBy(() -> new HttpCaptureClient(properties("http://example.com"), TOKENS))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new HttpCaptureClient(properties("https://user@example.com"), TOKENS))
			.isInstanceOf(IllegalArgumentException.class);
	}

}
