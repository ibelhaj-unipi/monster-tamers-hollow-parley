package it.unipi.monstertamers.encounterservice;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import it.unipi.monstertamers.encounterservice.client.*;
import it.unipi.monstertamers.encounterservice.delegation.DelegatedCredentials;
import it.unipi.monstertamers.encounterservice.delegation.DelegatedCredentials.*;
import it.unipi.monstertamers.encounterservice.delegation.JdbcDelegationStore;
import it.unipi.monstertamers.encounterservice.persistence.SettlementRepository;
import it.unipi.monstertamers.encounterservice.service.SettlementService;

@Testcontainers
class DelegationPersistenceIntegrationTests {

	@Container
	static final PostgreSQLContainer POSTGRES = EncounterPostgres.create("delegation_test");
	static JdbcTemplate owner;
	static JdbcTemplate runtime;
	static DriverManagerDataSource runtimeDataSource;
	final UUID encounter = UUID.randomUUID();
	final UUID operation = UUID.randomUUID();
	final UUID player = UUID.randomUUID();
	final UUID sighting = UUID.randomUUID();
	final UUID species = UUID.randomUUID();
	final Instant now = Instant.parse("2026-12-15T12:00:00Z");
	JdbcDelegationStore store;

	@BeforeAll
	static void install() throws Exception {
		assertThat(EncounterMigrationCommand.run(Map.of("ENCOUNTER_DB_URL", POSTGRES.getJdbcUrl(),
				"ENCOUNTER_DB_MIGRATION_USER", EncounterPostgres.MIGRATION_USER,
				"ENCOUNTER_DB_MIGRATION_PASSWORD", EncounterPostgres.MIGRATION_PASSWORD,
				"ENCOUNTER_DB_RUNTIME_USER", EncounterPostgres.RUNTIME_USER), System.err)).isZero();
		owner = new JdbcTemplate(new DriverManagerDataSource(POSTGRES.getJdbcUrl(),
				EncounterPostgres.MIGRATION_USER, EncounterPostgres.MIGRATION_PASSWORD));
		try (var input = new ClassPathResource("delegation/experimental-links.sql").getInputStream()) {
			owner.execute(new String(input.readAllBytes(), StandardCharsets.UTF_8));
		}
		owner.execute("GRANT SELECT, INSERT, UPDATE(auth_state) ON encounter_service.experimental_delegation_links TO encounter_runtime");
		runtimeDataSource = new DriverManagerDataSource(POSTGRES.getJdbcUrl(),
				EncounterPostgres.RUNTIME_USER, EncounterPostgres.RUNTIME_PASSWORD);
		runtime = new JdbcTemplate(runtimeDataSource);
	}

	@BeforeEach
	void reservation() {
		store = new JdbcDelegationStore(runtime);
		runtime.update("""
				INSERT INTO encounter_service.sightings
				(sighting_id, player_id, species_id, rarity, tier, rules_version, content_version,
				 jitter_force, jitter_cunning, jitter_empathy, status)
				VALUES (?, ?, ?, 'COMMON', 1, 'v1.0', 'v1.0', 0, 0, 0, 'RESERVED')
				""", sighting, player, species);
		runtime.update("""
				INSERT INTO encounter_service.encounter_operations
				(operation_id, player_id, idempotency_key, request_digest, sighting_id, encounter_id, status)
				VALUES (?, ?, ?, ?, ?, ?, 'RESOLVING')
				""", operation, player, "delegation-" + encounter, "a".repeat(64), sighting, encounter);
	}

	@Test
	void bindingSurvivesFreshConnectionAndRejectsCrossPlayerInsertion() {
		Binding binding = binding(now.plusSeconds(60));
		assertThatThrownBy(() -> runtime.update("""
				INSERT INTO encounter_service.experimental_delegation_links
				(encounter_id, player_id, grant_id, issuer, client_id, created_at, expires_at, auth_state)
				VALUES (?, ?, ?, 'https://id.example', 'encounter-service', now(), now()+interval '1 minute', 'ACTIVE')
				""", encounter, UUID.randomUUID(), UUID.randomUUID())).isInstanceOf(DataAccessException.class);
		assertThat(store.insert(binding)).isEqualTo(binding);
		JdbcDelegationStore restarted = new JdbcDelegationStore(new JdbcTemplate(new DriverManagerDataSource(
				POSTGRES.getJdbcUrl(), EncounterPostgres.RUNTIME_USER, EncounterPostgres.RUNTIME_PASSWORD)));
		assertThat(restarted.find(encounter)).contains(binding);
	}

	@Test
	void concurrentIdenticalBindingsCommitOneImmutableRow() throws Exception {
		Binding binding = binding(now.plusSeconds(60));
		CountDownLatch start = new CountDownLatch(1);
		try (var pool = Executors.newFixedThreadPool(8)) {
			List<Future<Binding>> calls = new ArrayList<>();
			for (int index = 0; index < 12; index++) {
				calls.add(pool.submit(() -> { start.await(); return store.insert(binding); }));
			}
			start.countDown();
			for (Future<Binding> call : calls) {
				assertThat(call.get(15, TimeUnit.SECONDS)).isEqualTo(binding);
			}
		}
		assertThat(runtime.queryForObject("SELECT count(*) FROM encounter_service.experimental_delegation_links WHERE encounter_id=?", Long.class, encounter)).isEqualTo(1);
	}

	@Test
	void runtimeCannotRetargetExtendDeleteOrCreateSchemaObjects() {
		store.insert(binding(now.plusSeconds(60)));
		for (String assignment : List.of("grant_id=gen_random_uuid()", "player_id=gen_random_uuid()",
				"issuer='https://other.example'", "client_id='other-client'", "expires_at=now()+interval '1 day'")) {
			assertThatThrownBy(() -> runtime.update("UPDATE encounter_service.experimental_delegation_links SET " + assignment + " WHERE encounter_id=?", encounter)).isInstanceOf(DataAccessException.class);
		}
		assertThatThrownBy(() -> runtime.update("DELETE FROM encounter_service.experimental_delegation_links WHERE encounter_id=?", encounter)).isInstanceOf(DataAccessException.class);
		assertThatThrownBy(() -> runtime.execute("CREATE TABLE encounter_service.unauthorized_delegation (id int)")).isInstanceOf(DataAccessException.class);
	}

	@Test
	void authorizationRequiredAndClosedCannotBeReopened() {
		store.insert(binding(now.plusSeconds(60)));
		store.authorizationRequired(encounter);
		assertThatThrownBy(() -> runtime.update("UPDATE encounter_service.experimental_delegation_links SET auth_state='ACTIVE' WHERE encounter_id=?", encounter)).isInstanceOf(DataAccessException.class);
		assertThatThrownBy(() -> store.closed(encounter)).isInstanceOf(DataAccessException.class);
		commitResult();
		reconcileWithControlledReceipts();
		store.closed(encounter);
		assertThatThrownBy(() -> runtime.update("UPDATE encounter_service.experimental_delegation_links SET auth_state='AUTHORIZATION_REQUIRED' WHERE encounter_id=?", encounter)).isInstanceOf(DataAccessException.class);
		assertThat(store.find(encounter).orElseThrow().grant().state()).isEqualTo(State.CLOSED);
	}

	@Test
	void snapshotAndSettlementAuthorityFollowDurableEncounterState() {
		assertThat(store.eligible(encounter, player, true)).isTrue();
		assertThat(store.eligible(encounter, player, false)).isFalse();
		assertThat(store.eligible(encounter, UUID.randomUUID(), true)).isFalse();
		commitResult();
		assertThat(store.eligible(encounter, player, true)).isFalse();
		assertThat(store.eligible(encounter, player, false)).isTrue();
		assertThat(store.reconciled(encounter, player)).isFalse();
	}

	@Test
	void realSettlementServiceKeepsResultAndIntentPendingAtGrantExpiry() {
		store.insert(binding(now));
		commitResult();
		Issuer issuer = mock(Issuer.class);
		DelegatedCredentials broker = new DelegatedCredentials(store, issuer, Clock.fixed(now, ZoneOffset.UTC),
				"https://identity.example/realms/game", "encounter-service");
		CapturePort capture = new CapturePort() {
			@Override public CollectionReceipt put(CaptureCommand command) {
				broker.forCall(command.encounterId(), command.playerId(), Operation.CAPTURE_WRITE, null)
						.bearer(ServiceCredentials.COLLECTION, command.playerId());
				throw new AssertionError("Expired authority reached recipient");
			}
			@Override public CollectionReceipt get(UUID id, UUID actingPlayer) {
				broker.forCall(id, actingPlayer, Operation.CAPTURE_READ, null)
						.bearer(ServiceCredentials.COLLECTION, actingPlayer);
				throw new AssertionError("Expired authority reached receipt lookup");
			}
		};
		StandingPort standing = mock(StandingPort.class);
		SettlementService settlement = new SettlementService(new SettlementRepository(runtime), capture, standing,
				new TransactionTemplate(new JdbcTransactionManager(runtimeDataSource)));
		String immutableBefore = runtime.queryForObject("SELECT details::text || result_digest FROM encounter_service.encounters WHERE encounter_id=?", String.class, encounter);
		assertThat(settlement.processOne(encounter)).isEqualTo(SettlementService.Result.PENDING);
		assertThat(runtime.queryForMap("SELECT status, last_error_code, collection_receipt, standing_receipt FROM encounter_service.settlement_intents WHERE encounter_id=?", encounter))
				.containsEntry("status", "PENDING").containsEntry("last_error_code", "AUTHORIZATION_REQUIRED")
				.containsEntry("collection_receipt", null).containsEntry("standing_receipt", null);
		assertThat(runtime.queryForObject("SELECT effects_status FROM encounter_service.encounters WHERE encounter_id=?", String.class, encounter)).isEqualTo("PENDING");
		assertThat(runtime.queryForObject("SELECT details::text || result_digest FROM encounter_service.encounters WHERE encounter_id=?", String.class, encounter)).isEqualTo(immutableBefore);
		assertThat(store.find(encounter).orElseThrow().grant().state()).isEqualTo(State.AUTHORIZATION_REQUIRED);
		verifyNoInteractions(issuer, standing);
	}

	private void reconcileWithControlledReceipts() {
		CollectionReceipt collection = new CollectionReceipt(UUID.randomUUID(), player, encounter, "1", "c".repeat(64),
				"v1.0", "b".repeat(64), "ACCORD", 1, species, "NEW_SPECIES", null, 1,
				new CollectionReceipt.BonusEntitlement(UUID.randomUUID(), "NONE", "0"), "fixture-v1", now.toString());
		StandingReceipt receipt = new StandingReceipt(UUID.randomUUID(), player, encounter, "1", "c".repeat(64),
				collection.receiptId(), ReceiptDigests.collectionReceipt(collection), collection.bonusEntitlement().entitlementId(),
				"10", "0", "10", "0", "10", 1, UUID.randomUUID(), now.plusSeconds(1).toString());
		CapturePort capture = mock(CapturePort.class);
		StandingPort standing = mock(StandingPort.class);
		when(capture.put(any())).thenReturn(collection);
		when(standing.put(any())).thenReturn(receipt);
		SettlementService settlement = new SettlementService(new SettlementRepository(runtime), capture, standing,
				new TransactionTemplate(new JdbcTransactionManager(runtimeDataSource)));
		assertThat(settlement.processOne(encounter)).isEqualTo(SettlementService.Result.RECONCILED);
	}

	private Binding binding(Instant expiresAt) {
		return new Binding(new Grant(UUID.randomUUID(), encounter, player, now.minusSeconds(30), expiresAt, State.ACTIVE),
				"https://identity.example/realms/game", "encounter-service");
	}

	private void commitResult() {
		runtime.queryForList("SELECT * FROM encounter_service.commit_encounter_result(?, ?, ?, ?, 'v1.0', 'v1.0', ?, ?, 1, ?, 'ACCORD', ?::jsonb)",
				operation, player, encounter, sighting, "b".repeat(64), "c".repeat(64), species, "{\"fixture\":\"delegation-persistence\"}");
	}
}
