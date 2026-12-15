package it.unipi.monstertamers.encounterservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import it.unipi.monstertamers.encounterservice.api.ApiException;
import it.unipi.monstertamers.encounterservice.client.CapturePort;
import it.unipi.monstertamers.encounterservice.client.CollectionReceipt;
import it.unipi.monstertamers.encounterservice.client.PlayerDirectory;
import it.unipi.monstertamers.encounterservice.client.PlayerSnapshot;
import it.unipi.monstertamers.encounterservice.client.PlayerSnapshotPort;
import it.unipi.monstertamers.encounterservice.client.ReceiptDigests;
import it.unipi.monstertamers.encounterservice.client.RemoteCallException;
import it.unipi.monstertamers.encounterservice.client.StandingCommand;
import it.unipi.monstertamers.encounterservice.client.StandingPort;
import it.unipi.monstertamers.encounterservice.client.StandingReceipt;
import it.unipi.monstertamers.encounterservice.client.TeamSnapshot;
import it.unipi.monstertamers.encounterservice.client.TeamSnapshotPort;
import it.unipi.monstertamers.encounterservice.persistence.Operation;
import it.unipi.monstertamers.encounterservice.persistence.OperationRepository;
import it.unipi.monstertamers.encounterservice.persistence.SettlementIntent;
import it.unipi.monstertamers.encounterservice.persistence.SettlementRepository;
import it.unipi.monstertamers.encounterservice.persistence.Sighting;
import it.unipi.monstertamers.encounterservice.persistence.SightingRepository;
import it.unipi.monstertamers.encounterservice.rules.Charter;
import it.unipi.monstertamers.encounterservice.rules.Rarity;
import it.unipi.monstertamers.encounterservice.rules.Species;
import it.unipi.monstertamers.encounterservice.rules.SpeciesCatalog;
import it.unipi.monstertamers.encounterservice.rules.Stats;
import it.unipi.monstertamers.encounterservice.service.EncounterService;
import it.unipi.monstertamers.encounterservice.service.HistoryService;
import it.unipi.monstertamers.encounterservice.service.OperationView;
import it.unipi.monstertamers.encounterservice.service.PlayerContext;
import it.unipi.monstertamers.encounterservice.service.SettlementService;
import it.unipi.monstertamers.encounterservice.service.SightingService;
import tools.jackson.databind.JsonNode;

@SpringBootTest(properties = { "encounter.settlement.worker-enabled=false", "encounter.admission-timeout-seconds=0" })
@Import(EncounterPersistenceIntegrationTests.Ports.class)
@Testcontainers
class EncounterPersistenceIntegrationTests {

	@Container
	static final PostgreSQLContainer POSTGRES = EncounterPostgres.create("encounter_db");

	/** Mocked snapshot, capture, standing and directory ports: no live Collection or Player is required. */
	@TestConfiguration
	static class Ports {

		@Bean
		@Primary
		TeamSnapshotPort teamSnapshotPort() {
			return mock(TeamSnapshotPort.class);
		}

		@Bean
		@Primary
		PlayerSnapshotPort playerSnapshotPort() {
			return mock(PlayerSnapshotPort.class);
		}

		@Bean
		@Primary
		CapturePort capturePort() {
			return mock(CapturePort.class);
		}

		@Bean
		@Primary
		StandingPort standingPort() {
			return mock(StandingPort.class);
		}

		@Bean
		@Primary
		PlayerDirectory playerDirectory() {
			return mock(PlayerDirectory.class);
		}

	}

	@DynamicPropertySource
	static void configure(DynamicPropertyRegistry registry) {
		registry.add("ENCOUNTER_OIDC_ISSUER", () -> "https://identity.example.test/encounter-test");
		registry.add("ENCOUNTER_OIDC_JWK_SET_URI", () -> "https://identity.example.test/jwks");
		registry.add("ENCOUNTER_OIDC_AUDIENCE", () -> "encounter-service-test");
		registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
		registry.add("spring.datasource.username", () -> EncounterPostgres.RUNTIME_USER);
		registry.add("spring.datasource.password", () -> EncounterPostgres.RUNTIME_PASSWORD);
		registry.add("spring.flyway.url", POSTGRES::getJdbcUrl);
		registry.add("spring.flyway.user", () -> EncounterPostgres.MIGRATION_USER);
		registry.add("spring.flyway.password", () -> EncounterPostgres.MIGRATION_PASSWORD);
		registry.add("spring.flyway.enabled", () -> "true");
		registry.add("spring.flyway.default-schema", () -> "encounter_service");
		registry.add("spring.flyway.schemas", () -> "encounter_service");
		registry.add("spring.flyway.placeholders.runtime-role", () -> EncounterPostgres.RUNTIME_USER);
	}

	@Autowired
	SightingService sightingService;
	@Autowired
	SightingRepository sightings;
	@Autowired
	OperationRepository operations;
	@Autowired
	EncounterService encounterService;
	@Autowired
	SettlementService settlementService;
	@Autowired
	SettlementRepository settlementRepository;
	@Autowired
	HistoryService historyService;
	@Autowired
	JdbcTemplate jdbc;
	@Autowired
	TeamSnapshotPort teamPort;
	@Autowired
	PlayerSnapshotPort playerPort;
	@Autowired
	CapturePort capturePort;
	@Autowired
	StandingPort standingPort;

	@BeforeEach
	void resetPorts() {
		reset(teamPort, playerPort, capturePort, standingPort);
	}

	// --- helpers --------------------------------------------------------------------------------------------

	private static PlayerContext player(int rank) {
		return new PlayerContext(UUID.randomUUID(), "https://identity.example.test", "subject-" + UUID.randomUUID(), rank,
				rank == 1 ? "0" : rank == 2 ? "30" : "120");
	}

	private Sighting openSighting(PlayerContext player, Species species, int tier, Stats jitter) {
		Sighting sighting = new Sighting(UUID.randomUUID(), player.playerId(), 1, species.id(), species.rarity(), tier,
				"v1.0", "v1.0", jitter, Sighting.OPEN, null);
		sightings.insert(sighting);
		return sighting;
	}

	private static TeamSnapshot team(PlayerContext player, UUID encounterId, Species... members) {
		return new TeamSnapshot(UUID.randomUUID(), encounterId, player.playerId(), "team-v1", "v1.0", "v1.0", "0",
				java.util.Arrays.stream(members).map(species -> new TeamSnapshot.Member(species.id(), "sv1",
						species.base(), 1, species.habitat(), species.trait(), species.rarity(), "e1")).toList());
	}

	private void stubSnapshots(PlayerContext player, int tier, Species... teamMembers) {
		doAnswer(call -> {
			var request = call.getArgument(0, it.unipi.monstertamers.encounterservice.client.TeamSnapshotRequest.class);
			return team(player, request.encounterId(), teamMembers);
		}).when(teamPort).snapshot(any());
		doAnswer(call -> {
			var request = call.getArgument(0, it.unipi.monstertamers.encounterservice.client.PlayerSnapshotRequest.class);
			return new PlayerSnapshot(UUID.randomUUID(), request.encounterId(), player.playerId(), tier,
					Charter.DROVER, "c1", player.standing(), player.rank(), "p1", "0", "v1.0");
		}).when(playerPort).snapshot(any());
	}

	private static EncounterService.AdmitRequest admitRequest(Sighting sighting) {
		return new EncounterService.AdmitRequest(sighting.sightingId(), 1,
				UUID.fromString("70000000-0000-4000-8000-000000000001"), "team-v1", "v1.0");
	}

	private long count(String table, String where, Object... args) {
		return jdbc.queryForObject("SELECT count(*) FROM encounter_service." + table + " WHERE " + where, Long.class, args);
	}

	// --- sightings --------------------------------------------------------------------------------------------

	@Test
	void getNeverGeneratesAndPostPersistsOneOpenSightingWithoutRedraw() {
		PlayerContext player = player(1);
		assertThat(sightingService.open(player)).isEmpty();
		assertThat(count("sightings", "player_id = ?", player.playerId())).isZero();

		var first = sightingService.request(player, "key-1", 1, "v1.0");
		assertThat(first.created()).isTrue();
		assertThat(count("sightings", "player_id = ? AND status = 'OPEN'", player.playerId())).isEqualTo(1);
		// The draws (including hidden jitters) are durable before the sighting is returned.
		assertThat(jdbc.queryForMap("SELECT jitter_force, jitter_cunning, jitter_empathy, tier FROM "
				+ "encounter_service.sightings WHERE sighting_id = ?", first.sighting().sightingId()))
			.containsKeys("jitter_force", "jitter_cunning", "jitter_empathy");

		var again = sightingService.request(player, "key-2", 3, "v1.0");
		assertThat(again.created()).isFalse();
		assertThat(again.sighting()).isEqualTo(first.sighting());
		assertThat(sightingService.request(player, "key-1", 1, "v1.0").sighting()).isEqualTo(first.sighting());
		assertThat(sightingService.open(player)).contains(first.sighting());
		assertThat(count("sightings", "player_id = ?", player.playerId())).isEqualTo(1);
		assertThatThrownBy(() -> sightingService.request(player, "key-1", 2, "v1.0"))
			.isInstanceOfSatisfying(ApiException.class, error -> assertThat(error.code()).isEqualTo("KEY_CONFLICT"));
	}

	@Test
	void databaseRejectsASecondOpenSightingForTheSamePlayer() {
		PlayerContext player = player(1);
		openSighting(player, SpeciesCatalog.DUNEKIT, 1, new Stats(0, 0, 0));
		assertThatThrownBy(() -> openSighting(player, SpeciesCatalog.MOSSGRUM, 1, new Stats(0, 0, 0)))
			.isInstanceOf(DuplicateKeyException.class);
		// A different player is unaffected.
		openSighting(player(1), SpeciesCatalog.MOSSGRUM, 1, new Stats(0, 0, 0));
	}

	@Test
	void lockedTierIsRejectedBeforeAnyDrawIsPersisted() {
		PlayerContext player = player(1);
		assertThatThrownBy(() -> sightingService.request(player, "key-tier", 2, "v1.0"))
			.isInstanceOfSatisfying(ApiException.class, error -> {
				assertThat(error.status()).isEqualTo(422);
				assertThat(error.code()).isEqualTo("NOT_READY");
			});
		assertThat(count("sightings", "player_id = ?", player.playerId())).isZero();
		assertThat(sightingService.request(player(2), "key-tier", 2, "v1.0").created()).isTrue();
	}

	// --- admission, result commit and gate release -----------------------------------------------------------

	@Test
	void resultCommitsImmutablyWithNextSequenceIntentAndReleasesTheGate() {
		PlayerContext player = player(1);
		Sighting sighting = openSighting(player, SpeciesCatalog.DUNEKIT, 1, new Stats(0, 0, 0));
		stubSnapshots(player, 1, SpeciesCatalog.MOSSGRUM, SpeciesCatalog.QUILLWICK, SpeciesCatalog.GLIMMOTH);

		OperationView operation = encounterService.admit(player, "admit-1", admitRequest(sighting));

		assertThat(operation.status()).isEqualTo("RESULT_RECORDED");
		assertThat(operation.rejectionCode()).isNull();
		Map<String, Object> row = jdbc.queryForMap("SELECT * FROM encounter_service.encounters WHERE encounter_id = ?",
				operation.encounterId());
		assertThat(row.get("result_seq")).isEqualTo(1L);
		assertThat(row.get("outcome")).isEqualTo("ACCORD");
		assertThat(row.get("effects_status")).isEqualTo("PENDING");
		assertThat(row.get("result_digest")).asString().matches("[0-9a-f]{64}");
		String details = row.get("details").toString();
		assertThat(details).contains("\"jitter\"").contains("calculationTrace").contains("teamSnapshot");
		assertThat(jdbc.queryForObject("SELECT details #>> '{calculationTrace,teamPower,force}' FROM "
				+ "encounter_service.encounters WHERE encounter_id = ?", String.class, operation.encounterId()))
			.isEqualTo("14");
		assertThat(jdbc.queryForObject("SELECT details #>> '{calculationTrace,demand,empathy}' FROM "
				+ "encounter_service.encounters WHERE encounter_id = ?", String.class, operation.encounterId()))
			.isEqualTo("7");
		// Collection delivery intent was committed in the same transaction and binds the result digest.
		Map<String, Object> intent = jdbc.queryForMap("SELECT capture_command::text AS command, status FROM "
				+ "encounter_service.settlement_intents WHERE encounter_id = ?", operation.encounterId());
		assertThat(intent.get("status")).isEqualTo("PENDING");
		assertThat(intent.get("command").toString()).contains(row.get("result_digest").toString())
			.contains(SpeciesCatalog.DUNEKIT.id().toString()).contains("\"resultSeq\": \"1\"");
		assertThat(sightings.find(sighting.sightingId(), player.playerId()).orElseThrow().status())
			.isEqualTo(Sighting.CONSUMED);

		// The gate is released at RESULT_RECORDED even though rewards are still pending.
		var next = sightingService.request(player, "key-next", 1, "v1.0");
		assertThat(next.created()).isTrue();
		Sighting second = sightings.find(next.sighting().sightingId(), player.playerId()).orElseThrow();
		stubSnapshots(player, 1, SpeciesCatalog.MOSSGRUM, SpeciesCatalog.QUILLWICK, SpeciesCatalog.GLIMMOTH);
		OperationView secondOperation = encounterService.admit(player, "admit-2", admitRequest(second));
		assertThat(secondOperation.status()).isEqualTo("RESULT_RECORDED");
		assertThat(jdbc.queryForObject("SELECT result_seq FROM encounter_service.encounters WHERE encounter_id = ?",
				Long.class, secondOperation.encounterId())).isEqualTo(2L);
		assertThat(jdbc.queryForObject("SELECT last_result_seq FROM encounter_service.player_result_counters "
				+ "WHERE player_id = ?", Long.class, player.playerId())).isEqualTo(2L);
	}

	@Test
	void flawlessFixtureF04IsRecordedWithExactTraceAndCaptureIntent() {
		PlayerContext player = player(2);
		Sighting sighting = openSighting(player, SpeciesCatalog.MOSSGRUM, 1, new Stats(0, 0, 0));
		stubSnapshots(player, 1, SpeciesCatalog.SALTWYRM, SpeciesCatalog.HOLLOWSTAG, SpeciesCatalog.BOGWHISPER);

		OperationView operation = encounterService.admit(player, "f04", admitRequest(sighting));

		assertThat(operation.status()).isEqualTo("RESULT_RECORDED");
		JsonNode detail = historyService.detail(player, operation.encounterId());
		assertThat(detail.path("outcome").stringValue()).isEqualTo("FLAWLESS_ACCORD");
		assertThat(detail.path("calculationTrace").path("teamPower").path("force").intValue()).isEqualTo(22);
		assertThat(detail.path("calculationTrace").path("demand").path("force").intValue()).isEqualTo(14);
		assertThat(detail.path("resultSeq").stringValue()).isEqualTo("1");
		assertThat(detail.path("effectsStatus").stringValue()).isEqualTo("PENDING");
		assertThat(detail.path("sightingSnapshot").path("jitter").path("force").intValue()).isZero();
		assertThat(detail.path("settlement").path("status").stringValue()).isEqualTo("PENDING");
		JsonNode page = historyService.list(player, 10, null);
		assertThat(page.path("items")).hasSize(1);
		assertThat(page.path("nextCursor").isNull()).isTrue();
	}

	@Test
	void dependencyFailureRejectsAdmissionNeverRebuffAndLeavesNoSequenceGap() {
		PlayerContext player = player(1);
		Sighting sighting = openSighting(player, SpeciesCatalog.DUNEKIT, 1, new Stats(0, 0, 0));
		stubSnapshots(player, 1, SpeciesCatalog.MOSSGRUM, SpeciesCatalog.QUILLWICK, SpeciesCatalog.GLIMMOTH);
		doThrow(RemoteCallException.unavailable()).when(teamPort).snapshot(any());

		OperationView rejected = encounterService.admit(player, "outage-1", admitRequest(sighting));

		assertThat(rejected.status()).isEqualTo("ADMISSION_REJECTED");
		assertThat(rejected.rejectionCode()).isEqualTo("DEPENDENCY_UNAVAILABLE");
		assertThat(count("encounters", "player_id = ?", player.playerId())).isZero();
		assertThat(count("settlement_intents", "player_id = ?", player.playerId())).isZero();
		assertThat(sightings.find(sighting.sightingId(), player.playerId()).orElseThrow().status())
			.isEqualTo(Sighting.OPEN);

		// The reservation and gate are released: a new key admits the same sighting and gets resultSeq 1.
		stubSnapshots(player, 1, SpeciesCatalog.MOSSGRUM, SpeciesCatalog.QUILLWICK, SpeciesCatalog.GLIMMOTH);
		OperationView accepted = encounterService.admit(player, "outage-2", admitRequest(sighting));
		assertThat(accepted.status()).isEqualTo("RESULT_RECORDED");
		assertThat(jdbc.queryForObject("SELECT result_seq FROM encounter_service.encounters WHERE encounter_id = ?",
				Long.class, accepted.encounterId())).isEqualTo(1L);
	}

	@Test
	void invalidTeamIsRejectedWithRemoteCodeAndTierMismatchIsTechnical() {
		PlayerContext player = player(1);
		Sighting sighting = openSighting(player, SpeciesCatalog.DUNEKIT, 1, new Stats(0, 0, 0));
		stubSnapshots(player, 1, SpeciesCatalog.MOSSGRUM);
		doThrow(new RemoteCallException(422, "TEAM_INVALID", false)).when(teamPort).snapshot(any());
		OperationView invalid = encounterService.admit(player, "team-invalid", admitRequest(sighting));
		assertThat(invalid.status()).isEqualTo("ADMISSION_REJECTED");
		assertThat(invalid.rejectionCode()).isEqualTo("TEAM_INVALID");

		stubSnapshots(player, 2, SpeciesCatalog.MOSSGRUM);
		OperationView mismatch = encounterService.admit(player, "tier-mismatch", admitRequest(sighting));
		assertThat(mismatch.status()).isEqualTo("ADMISSION_REJECTED");
		assertThat(mismatch.rejectionCode()).isEqualTo("RULESET_MISMATCH");
		assertThat(count("encounters", "player_id = ?", player.playerId())).isZero();
	}

	@Test
	void exactReplayReturnsTheSameOperationWithoutCallingPortsAgain() {
		PlayerContext player = player(1);
		Sighting sighting = openSighting(player, SpeciesCatalog.DUNEKIT, 1, new Stats(0, 0, 0));
		stubSnapshots(player, 1, SpeciesCatalog.MOSSGRUM, SpeciesCatalog.QUILLWICK, SpeciesCatalog.GLIMMOTH);

		OperationView first = encounterService.admit(player, "replay", admitRequest(sighting));
		OperationView replay = encounterService.admit(player, "replay", admitRequest(sighting));

		assertThat(replay.operationId()).isEqualTo(first.operationId());
		assertThat(replay.status()).isEqualTo("RESULT_RECORDED");
		verify(teamPort, times(1)).snapshot(any());
		assertThat(count("encounters", "player_id = ?", player.playerId())).isEqualTo(1);
		var changed = new EncounterService.AdmitRequest(sighting.sightingId(), 1, UUID.randomUUID(), "team-v1", "v1.0");
		assertThatThrownBy(() -> encounterService.admit(player, "replay", changed))
			.isInstanceOfSatisfying(ApiException.class, error -> assertThat(error.code()).isEqualTo("KEY_CONFLICT"));
		var changedVersion = new EncounterService.AdmitRequest(sighting.sightingId(), 1,
				admitRequest(sighting).teamId(), "team-v2", "v1.0");
		assertThatThrownBy(() -> encounterService.admit(player, "replay", changedVersion))
			.isInstanceOfSatisfying(ApiException.class, error -> assertThat(error.code()).isEqualTo("KEY_CONFLICT"));
		assertThat(encounterService.operation(player, first.operationId()).status()).isEqualTo("RESULT_RECORDED");
		assertThatThrownBy(() -> encounterService.operation(player(1), first.operationId()))
			.isInstanceOfSatisfying(ApiException.class, error -> assertThat(error.status()).isEqualTo(404));
	}

	@Test
	void inFlightAdmissionHoldsTheGateAndStaleSightingsAreUnavailable() {
		PlayerContext player = player(1);
		Sighting held = openSighting(player, SpeciesCatalog.DUNEKIT, 1, new Stats(0, 0, 0));
		// Simulate another admission currently resolving for this player.
		assertThat(sightings.reserve(held.sightingId(), player.playerId(), 1)).isTrue();
		operations.insert(UUID.randomUUID(), player.playerId(), "other-key", "a".repeat(64), held.sightingId(),
				UUID.randomUUID());

		assertThatThrownBy(() -> sightingService.request(player, "new-sighting", 1, "v1.0"))
			.isInstanceOfSatisfying(ApiException.class, error -> assertThat(error.code()).isEqualTo("GAMEPLAY_IN_PROGRESS"));
		assertThatThrownBy(() -> encounterService.admit(player, "blocked", admitRequest(held)))
			.isInstanceOfSatisfying(ApiException.class, error -> assertThat(error.code()).isEqualTo("GAMEPLAY_IN_PROGRESS"));
		verify(teamPort, never()).snapshot(any());

		PlayerContext other = player(1);
		Sighting fresh = openSighting(other, SpeciesCatalog.DUNEKIT, 1, new Stats(0, 0, 0));
		var wrongVersion = new EncounterService.AdmitRequest(fresh.sightingId(), 2, UUID.randomUUID(), "team-v1", "v1.0");
		assertThatThrownBy(() -> encounterService.admit(other, "version", wrongVersion))
			.isInstanceOfSatisfying(ApiException.class, error -> assertThat(error.code()).isEqualTo("VERSION_CONFLICT"));
		var foreign = new EncounterService.AdmitRequest(held.sightingId(), 1, UUID.randomUUID(), "team-v1", "v1.0");
		assertThatThrownBy(() -> encounterService.admit(other, "foreign", foreign))
			.isInstanceOfSatisfying(ApiException.class, error -> assertThat(error.code()).isEqualTo("SIGHTING_UNAVAILABLE"));
		assertThat(sightings.find(fresh.sightingId(), other.playerId()).orElseThrow().status()).isEqualTo(Sighting.OPEN);
	}

	@Test
	void staleAdmissionsExpireAsTechnicalRejectionsAndReleaseTheSighting() {
		PlayerContext player = player(1);
		Sighting held = openSighting(player, SpeciesCatalog.DUNEKIT, 1, new Stats(0, 0, 0));
		assertThat(sightings.reserve(held.sightingId(), player.playerId(), 1)).isTrue();
		UUID operationId = UUID.randomUUID();
		operations.insert(operationId, player.playerId(), "stale", "b".repeat(64), held.sightingId(), UUID.randomUUID());
		assertThat(encounterService.expireStaleAdmissions()).isGreaterThanOrEqualTo(1);
		Operation expired = operations.findById(operationId).orElseThrow();
		assertThat(expired.status()).isEqualTo(Operation.ADMISSION_REJECTED);
		assertThat(sightings.find(held.sightingId(), player.playerId()).orElseThrow().status()).isEqualTo(Sighting.OPEN);
	}

	// --- immutability and fake RESOLVED rejection ------------------------------------------------------------

	@Test
	void runtimeRoleCannotForgeOrEditResultsAndGuardsRejectFakeResolvedRows() {
		PlayerContext player = player(1);
		Sighting sighting = openSighting(player, SpeciesCatalog.DUNEKIT, 1, new Stats(0, 0, 0));
		stubSnapshots(player, 1, SpeciesCatalog.MOSSGRUM, SpeciesCatalog.QUILLWICK, SpeciesCatalog.GLIMMOTH);
		OperationView operation = encounterService.admit(player, "immutable", admitRequest(sighting));
		UUID encounterId = operation.encounterId();

		assertThatThrownBy(() -> jdbc.update("UPDATE encounter_service.encounters SET outcome = 'REBUFF' "
				+ "WHERE encounter_id = ?", encounterId)).isInstanceOf(DataAccessException.class);
		assertThatThrownBy(() -> jdbc.update("UPDATE encounter_service.encounters SET effects_status = 'RECONCILED' "
				+ "WHERE encounter_id = ?", encounterId)).isInstanceOf(DataAccessException.class);
		assertThatThrownBy(() -> jdbc.update("DELETE FROM encounter_service.encounters WHERE encounter_id = ?", encounterId))
			.isInstanceOf(DataAccessException.class);
		assertThatThrownBy(() -> jdbc.update("INSERT INTO encounter_service.encounters (encounter_id, operation_id, "
				+ "player_id, sighting_id, result_seq, rules_version, content_version, policy_digest, result_digest, "
				+ "tier, wild_species_id, outcome, details) VALUES (gen_random_uuid(), ?, ?, ?, 9, 'v1.0', 'v1.0', "
				+ "repeat('a', 64), repeat('b', 64), 1, ?, 'FLAWLESS_ACCORD', '{}'::jsonb)", operation.operationId(),
				player.playerId(), sighting.sightingId(), SpeciesCatalog.DUNEKIT.id()))
			.isInstanceOf(DataAccessException.class);
		// A fake RESULT_RECORDED for an operation without a result is rejected by the transition trigger.
		PlayerContext other = player(1);
		Sighting otherSighting = openSighting(other, SpeciesCatalog.DUNEKIT, 1, new Stats(0, 0, 0));
		assertThat(sightings.reserve(otherSighting.sightingId(), other.playerId(), 1)).isTrue();
		UUID fakeOperation = UUID.randomUUID();
		operations.insert(fakeOperation, other.playerId(), "fake", "c".repeat(64), otherSighting.sightingId(), UUID.randomUUID());
		assertThatThrownBy(() -> jdbc.update("UPDATE encounter_service.encounter_operations SET status = 'RESULT_RECORDED' "
				+ "WHERE operation_id = ?", fakeOperation)).isInstanceOf(DataAccessException.class);
		assertThatThrownBy(() -> jdbc.update("UPDATE encounter_service.encounter_operations SET status = 'RESOLVING' "
				+ "WHERE operation_id = ?", operation.operationId())).isInstanceOf(DataAccessException.class);
		// The commit function refuses to record results for unknown, unresolved or foreign operations.
		assertThatThrownBy(() -> jdbc.queryForList("SELECT * FROM encounter_service.commit_encounter_result(?, ?, ?, ?, "
				+ "'v1.0', 'v1.0', repeat('a', 64), repeat('b', 64), 1, ?, 'ACCORD', '{}'::jsonb)", fakeOperation,
				other.playerId(), UUID.randomUUID(), otherSighting.sightingId(), SpeciesCatalog.DUNEKIT.id()))
			.isInstanceOf(DataAccessException.class);
		assertThatThrownBy(() -> jdbc.queryForList("SELECT * FROM encounter_service.commit_encounter_result(?, ?, ?, ?, "
				+ "'v1.0', 'v1.0', repeat('a', 64), repeat('b', 64), 1, ?, 'ACCORD', '{}'::jsonb)", UUID.randomUUID(),
				other.playerId(), UUID.randomUUID(), otherSighting.sightingId(), SpeciesCatalog.DUNEKIT.id()))
			.isInstanceOf(DataAccessException.class);
		assertThat(count("encounters", "player_id = ?", other.playerId())).isZero();

		// Even the schema owner cannot insert a fake RESOLVED row without a RESOLVING operation.
		try (var connection = java.sql.DriverManager.getConnection(POSTGRES.getJdbcUrl(), EncounterPostgres.MIGRATION_USER,
				EncounterPostgres.MIGRATION_PASSWORD); var statement = connection.createStatement()) {
			assertThatThrownBy(() -> statement.executeUpdate("INSERT INTO encounter_service.encounters (encounter_id, "
					+ "operation_id, player_id, sighting_id, result_seq, rules_version, content_version, policy_digest, "
					+ "result_digest, tier, wild_species_id, outcome, details) VALUES (gen_random_uuid(), '"
					+ fakeOperation + "', '" + other.playerId() + "', '" + otherSighting.sightingId() + "', 1, 'v1.0', "
					+ "'v1.0', repeat('a', 64), repeat('b', 64), 1, '" + SpeciesCatalog.DUNEKIT.id()
					+ "', 'ACCORD', '{}'::jsonb)")).isInstanceOf(java.sql.SQLException.class);
			assertThatThrownBy(() -> statement.executeUpdate("UPDATE encounter_service.encounters SET details = '{}'::jsonb "
					+ "WHERE encounter_id = '" + encounterId + "'")).isInstanceOf(java.sql.SQLException.class);
		}
		catch (java.sql.SQLException error) {
			throw new IllegalStateException(error);
		}
	}

	// --- settlement ----------------------------------------------------------------------------------------------

	private CollectionReceipt receiptFor(JsonNodeCommand command) {
		return new CollectionReceipt(UUID.randomUUID(), command.playerId, command.encounterId, command.resultSeq,
				command.resultDigest, "v1.0", command.policyDigest, command.outcome, command.tier, command.speciesId,
				"NEW_SPECIES", null, 1, new CollectionReceipt.BonusEntitlement(UUID.randomUUID(), "NONE", "0"),
				"collection-v1", Instant.parse("2026-12-08T00:00:00Z").toString());
	}

	private record JsonNodeCommand(UUID playerId, UUID encounterId, String resultSeq, String resultDigest,
			String policyDigest, String outcome, int tier, UUID speciesId) {
	}

	private JsonNodeCommand captureOf(UUID encounterId) {
		JsonNode node = Json.MAPPER.readTree(jdbc.queryForObject("SELECT capture_command::text FROM "
				+ "encounter_service.settlement_intents WHERE encounter_id = ?", String.class, encounterId));
		return new JsonNodeCommand(UUID.fromString(node.path("playerId").stringValue()),
				UUID.fromString(node.path("encounterId").stringValue()), node.path("resultSeq").stringValue(),
				node.path("resultDigest").stringValue(), node.path("policyDigest").stringValue(),
				node.path("outcome").stringValue(), node.path("tier").intValue(),
				UUID.fromString(node.path("speciesId").stringValue()));
	}

	@Test
	void settlementRecoversLostAcknowledgementsViaGetBeforeRequiringAnotherPut() {
		PlayerContext player = player(1);
		Sighting sighting = openSighting(player, SpeciesCatalog.DUNEKIT, 1, new Stats(0, 0, 0));
		stubSnapshots(player, 1, SpeciesCatalog.MOSSGRUM, SpeciesCatalog.QUILLWICK, SpeciesCatalog.GLIMMOTH);
		UUID encounterId = encounterService.admit(player, "lost-ack", admitRequest(sighting)).encounterId();
		JsonNodeCommand command = captureOf(encounterId);
		CollectionReceipt receipt = receiptFor(command);
		StandingReceipt standing = new StandingReceipt(UUID.randomUUID(), command.playerId, encounterId, command.resultSeq,
				command.resultDigest, receipt.receiptId(), ReceiptDigests.collectionReceipt(receipt),
				receipt.bonusEntitlement().entitlementId(), "10", "0", "10", "0", "10", 1, UUID.randomUUID(),
				"2026-12-08T00:00:01Z");

		doThrow(RemoteCallException.unavailable()).when(capturePort).put(any());
		doReturn(receipt).when(capturePort).get(encounterId, player.playerId());
		doThrow(RemoteCallException.unavailable()).when(standingPort).put(any());
		doReturn(standing).when(standingPort).get(encounterId, player.playerId());

		assertThat(settlementService.processOne(encounterId)).isEqualTo(SettlementService.Result.RECONCILED);
		verify(capturePort).get(encounterId, player.playerId());
		verify(standingPort).get(encounterId, player.playerId());
		assertThat(jdbc.queryForObject("SELECT effects_status FROM encounter_service.encounters WHERE encounter_id = ?",
				String.class, encounterId)).isEqualTo("RECONCILED");
	}

	@Test
	void settlementStaysPendingWhileCollectionIsUnavailableThenReconcilesWithReceipts() {
		PlayerContext player = player(1);
		Sighting sighting = openSighting(player, SpeciesCatalog.DUNEKIT, 1, new Stats(0, 0, 0));
		stubSnapshots(player, 1, SpeciesCatalog.MOSSGRUM, SpeciesCatalog.QUILLWICK, SpeciesCatalog.GLIMMOTH);
		OperationView operation = encounterService.admit(player, "settle", admitRequest(sighting));
		UUID encounterId = operation.encounterId();

		// Collection unavailable: the intent stays PENDING, the result and gate are untouched, Player is not called.
		doThrow(RemoteCallException.unavailable()).when(capturePort).put(any());
		doThrow(RemoteCallException.unavailable()).when(capturePort).get(encounterId, player.playerId());
		assertThat(settlementService.processOne(encounterId)).isEqualTo(SettlementService.Result.PENDING);
		verify(capturePort).get(encounterId, player.playerId());
		verify(standingPort, never()).put(any());
		assertThat(jdbc.queryForObject("SELECT status FROM encounter_service.settlement_intents WHERE encounter_id = ?",
				String.class, encounterId)).isEqualTo("PENDING");
		assertThat(jdbc.queryForObject("SELECT last_error_code FROM encounter_service.settlement_intents "
				+ "WHERE encounter_id = ?", String.class, encounterId)).isEqualTo("DEPENDENCY_UNAVAILABLE");
		assertThat(encounterService.operation(player, operation.operationId()).status()).isEqualTo("RESULT_RECORDED");
		assertThat(sightingService.request(player, "after-outage", 1, "v1.0").created()).isTrue();

		// Collection answers but Player is down: the Collection receipt is stored, Standing stays pending.
		JsonNodeCommand command = captureOf(encounterId);
		CollectionReceipt receipt = receiptFor(command);
		reset(capturePort);
		doReturn(receipt).when(capturePort).put(any());
		doThrow(new RemoteCallException(409, "SEQUENCE_GAP", true)).when(standingPort).put(any());
		doThrow(RemoteCallException.unavailable()).when(standingPort).get(encounterId, player.playerId());
		assertThat(settlementService.processOne(encounterId)).isEqualTo(SettlementService.Result.PENDING);
		verify(standingPort).get(encounterId, player.playerId());
		assertThat(jdbc.queryForObject("SELECT collection_receipt_digest FROM encounter_service.settlement_intents "
				+ "WHERE encounter_id = ?", String.class, encounterId)).isEqualTo(ReceiptDigests.collectionReceipt(receipt));

		// Player answers: both receipts are durable and the result projects to RECONCILED.
		StandingReceipt standing = new StandingReceipt(UUID.randomUUID(), command.playerId, encounterId, command.resultSeq,
				command.resultDigest, receipt.receiptId(), ReceiptDigests.collectionReceipt(receipt),
				receipt.bonusEntitlement().entitlementId(), "10", "0", "10", "0", "10", 1, UUID.randomUUID(),
				"2026-12-08T00:00:01Z");
		reset(standingPort);
		doReturn(standing).when(standingPort).put(any());
		assertThat(settlementService.processOne(encounterId)).isEqualTo(SettlementService.Result.RECONCILED);

		var captor = org.mockito.ArgumentCaptor.forClass(StandingCommand.class);
		verify(standingPort).put(captor.capture());
		assertThat(captor.getValue().collectionReceiptId()).isEqualTo(receipt.receiptId());
		assertThat(captor.getValue().collectionReceiptDigest()).isEqualTo(ReceiptDigests.collectionReceipt(receipt));
		assertThat(captor.getValue().resultDigest()).isEqualTo(command.resultDigest);
		assertThat(captor.getValue().outcome()).isEqualTo("ACCORD");
		assertThat(captor.getValue().speciesId()).isEqualTo(SpeciesCatalog.DUNEKIT.id());
		assertThat(jdbc.queryForObject("SELECT effects_status FROM encounter_service.encounters WHERE encounter_id = ?",
				String.class, encounterId)).isEqualTo("RECONCILED");
		assertThat(encounterService.operation(player, operation.operationId()).status()).isEqualTo("RECONCILED");
		assertThat(historyService.detail(player, encounterId).path("settlement").path("standingReceiptId").stringValue())
			.isEqualTo(standing.receiptId().toString());
		// Reconciliation never edited the immutable result facts, and replay is a no-op.
		assertThat(settlementService.processOne(encounterId)).isEqualTo(SettlementService.Result.RECONCILED);
		verify(capturePort, times(1)).put(any());
	}

	@Test
	void settlementProcessesOnlyTheLowestUnreconciledSequencePerPlayerAndFlagsContradictoryReceipts() {
		PlayerContext player = player(1);
		stubSnapshots(player, 1, SpeciesCatalog.MOSSGRUM, SpeciesCatalog.QUILLWICK, SpeciesCatalog.GLIMMOTH);
		Sighting first = openSighting(player, SpeciesCatalog.DUNEKIT, 1, new Stats(0, 0, 0));
		OperationView one = encounterService.admit(player, "seq-1", admitRequest(first));
		var next = sightingService.request(player, "seq-next", 1, "v1.0");
		Sighting secondSighting = sightings.find(next.sighting().sightingId(), player.playerId()).orElseThrow();
		OperationView two = encounterService.admit(player, "seq-2", admitRequest(secondSighting));

		doThrow(RemoteCallException.unavailable()).when(capturePort).put(any());
		doThrow(RemoteCallException.unavailable()).when(capturePort).get(any(), any());
		jdbc.update("UPDATE encounter_service.settlement_intents SET next_attempt_at = now() WHERE player_id = ?",
				player.playerId());
		assertThat(settlementService.processDue(50)).isZero();
		verify(capturePort).get(one.encounterId(), player.playerId());
		verify(capturePort, never()).get(two.encounterId(), player.playerId());
		// Only the first intent was attempted; the second waits behind it.
		assertThat(jdbc.queryForObject("SELECT attempts FROM encounter_service.settlement_intents WHERE encounter_id = ?",
				Integer.class, one.encounterId())).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT attempts FROM encounter_service.settlement_intents WHERE encounter_id = ?",
				Integer.class, two.encounterId())).isZero();

		// A receipt that contradicts the command goes to review instead of being applied or retried blindly.
		JsonNodeCommand command = captureOf(one.encounterId());
		CollectionReceipt wrong = new CollectionReceipt(UUID.randomUUID(), command.playerId, command.encounterId, "99",
				command.resultDigest, "v1.0", command.policyDigest, command.outcome, command.tier, command.speciesId,
				"NEW_SPECIES", null, 1, new CollectionReceipt.BonusEntitlement(UUID.randomUUID(), "NONE", "0"),
				"collection-v1", "2026-12-08T00:00:00Z");
		reset(capturePort);
		doReturn(wrong).when(capturePort).put(any());
		assertThat(settlementService.processOne(one.encounterId())).isEqualTo(SettlementService.Result.REQUIRES_REVIEW);
		assertThat(jdbc.queryForObject("SELECT effects_status FROM encounter_service.encounters WHERE encounter_id = ?",
				String.class, one.encounterId())).isEqualTo("REQUIRES_REVIEW");
		assertThat(encounterService.operation(player, one.operationId()).status()).isEqualTo("REQUIRES_REVIEW");
		verify(standingPort, never()).put(any());
	}

	@Test
	void expiredSettlementWorkerCannotMutateAnIntentAfterAnotherWorkerReclaimsIt() {
		PlayerContext player = player(1);
		Sighting sighting = openSighting(player, SpeciesCatalog.DUNEKIT, 1, new Stats(0, 0, 0));
		stubSnapshots(player, 1, SpeciesCatalog.MOSSGRUM, SpeciesCatalog.QUILLWICK, SpeciesCatalog.GLIMMOTH);
		UUID encounterId = encounterService.admit(player, "lease-race", admitRequest(sighting)).encounterId();

		SettlementIntent stale = settlementRepository.claim(encounterId, 60).orElseThrow();
		assertThat(stale.leaseId()).isNotNull();
		jdbc.update("UPDATE encounter_service.settlement_intents SET lease_until = clock_timestamp() - interval '1 second' "
				+ "WHERE encounter_id = ?", encounterId);

		SettlementIntent active = settlementRepository.claim(encounterId, 60).orElseThrow();
		assertThat(active.leaseId()).isNotNull().isNotEqualTo(stale.leaseId());

		JsonNodeCommand command = captureOf(encounterId);
		CollectionReceipt receipt = receiptFor(command);
		String digest = ReceiptDigests.collectionReceipt(receipt);
		StandingCommand standingCommand = new StandingCommand(command.playerId, command.encounterId, command.resultSeq,
				command.resultDigest, "v1.0", command.policyDigest, command.outcome, command.tier, command.speciesId,
				receipt.receiptId(), digest);

		assertThat(settlementRepository.saveCollectionReceipt(encounterId, stale.leaseId(),
				Json.write(Json.tree(receipt)), digest, Json.write(Json.tree(standingCommand)))).isFalse();
		assertThat(settlementRepository.defer(encounterId, stale.leaseId(), "STALE")).isFalse();
		assertThat(settlementRepository.requireReview(encounterId, stale.leaseId(), "STALE")).isFalse();
		assertThat(jdbc.queryForObject("SELECT lease_id FROM encounter_service.settlement_intents WHERE encounter_id = ?",
				UUID.class, encounterId)).isEqualTo(active.leaseId());
		assertThat(jdbc.queryForObject(
				"SELECT collection_receipt IS NULL AND status = 'PENDING' FROM encounter_service.settlement_intents "
						+ "WHERE encounter_id = ?",
				Boolean.class, encounterId)).isTrue();

		assertThat(settlementRepository.saveCollectionReceipt(encounterId, active.leaseId(),
				Json.write(Json.tree(receipt)), digest, Json.write(Json.tree(standingCommand)))).isTrue();
		StandingReceipt standing = new StandingReceipt(UUID.randomUUID(), command.playerId, encounterId, command.resultSeq,
				command.resultDigest, receipt.receiptId(), digest, receipt.bonusEntitlement().entitlementId(), "10", "0",
				"10", "0", "10", 1, UUID.randomUUID(), "2026-12-08T00:00:01Z");
		assertThat(settlementRepository.saveStandingReceiptAndReconcile(encounterId, stale.leaseId(),
				Json.write(Json.tree(standing)))).isFalse();
		assertThat(settlementRepository.saveStandingReceiptAndReconcile(encounterId, active.leaseId(),
				Json.write(Json.tree(standing)))).isTrue();
		assertThat(jdbc.queryForObject("SELECT status FROM encounter_service.settlement_intents WHERE encounter_id = ?",
				String.class, encounterId)).isEqualTo(SettlementIntent.RECONCILED);
	}

	@Test
	void historyIsPagedNewestFirstWithOpaqueCursor() {
		PlayerContext player = player(1);
		stubSnapshots(player, 1, SpeciesCatalog.MOSSGRUM, SpeciesCatalog.QUILLWICK, SpeciesCatalog.GLIMMOTH);
		List<UUID> encounters = new java.util.ArrayList<>();
		for (int index = 0; index < 3; index++) {
			Sighting sighting = openSighting(player, SpeciesCatalog.DUNEKIT, 1, new Stats(0, 0, 0));
			encounters.add(encounterService.admit(player, "page-" + index, admitRequest(sighting)).encounterId());
		}
		JsonNode first = historyService.list(player, 2, null);
		assertThat(first.path("items")).hasSize(2);
		assertThat(first.path("items").get(0).path("encounterId").stringValue()).isEqualTo(encounters.get(2).toString());
		assertThat(first.path("items").get(1).path("encounterId").stringValue()).isEqualTo(encounters.get(1).toString());
		String cursor = first.path("nextCursor").stringValue();
		assertThat(cursor).isNotBlank();
		JsonNode second = historyService.list(player, 2, cursor);
		assertThat(second.path("items")).hasSize(1);
		assertThat(second.path("items").get(0).path("encounterId").stringValue()).isEqualTo(encounters.get(0).toString());
		assertThat(second.path("nextCursor").isNull()).isTrue();
		assertThatThrownBy(() -> historyService.list(player, 0, null)).isInstanceOf(ApiException.class);
		assertThatThrownBy(() -> historyService.list(player, 2, "not-a-cursor")).isInstanceOf(ApiException.class);
		assertThatThrownBy(() -> historyService.detail(player(1), encounters.get(0))).isInstanceOf(ApiException.class);
	}

}
