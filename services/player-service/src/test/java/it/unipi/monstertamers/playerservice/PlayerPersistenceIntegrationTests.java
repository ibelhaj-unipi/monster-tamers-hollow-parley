package it.unipi.monstertamers.playerservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import it.unipi.monstertamers.playerservice.player.domain.Player;
import it.unipi.monstertamers.playerservice.player.persistence.PlayerRepository;

@SpringBootTest(properties="player.onboarding.worker-enabled=false")
@Testcontainers
class PlayerPersistenceIntegrationTests {

	private static final String MIGRATION_USER = "player_migrator";
	private static final String MIGRATION_PASSWORD = "migration-test-password";
	private static final String RUNTIME_USER = "player_runtime";
	private static final String RUNTIME_PASSWORD = "runtime-test-password";

	@Container
	static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine")
			.withDatabaseName("player_db")
			.withUsername("postgres")
			.withPassword("postgres-test-password")
			.withInitScript("db/init-player-roles.sql");

	@Autowired
	private it.unipi.monstertamers.playerservice.player.application.PlayerStateService stateService;

	@Autowired
	private PlayerRepository playerRepository;

	@Autowired
	private it.unipi.monstertamers.playerservice.player.persistence.PlayerStateRepository states;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@DynamicPropertySource
	static void configureDataSources(DynamicPropertyRegistry registry) {
		registry.add("PLAYER_OIDC_ISSUER", () -> "https://identity.example.test/player-service-test");
		registry.add("PLAYER_OIDC_JWK_SET_URI", () -> "https://identity.example.test/jwks");
		registry.add("PLAYER_OIDC_AUDIENCE", () -> "player-service-test");
		registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
		registry.add("spring.datasource.username", () -> RUNTIME_USER);
		registry.add("spring.datasource.password", () -> RUNTIME_PASSWORD);
		registry.add("spring.flyway.url", POSTGRES::getJdbcUrl);
		registry.add("spring.flyway.user", () -> MIGRATION_USER);
		registry.add("spring.flyway.password", () -> MIGRATION_PASSWORD);
		registry.add("spring.flyway.enabled", () -> "true");
		registry.add("spring.flyway.default-schema", () -> "player_service");
		registry.add("spring.flyway.schemas", () -> "player_service");
		registry.add("spring.flyway.placeholders.runtime-role", () -> RUNTIME_USER);
	}

	@Test
	void flywayCreatesConstrainedPlayerTableAndAllowsCreateAndRead() {
		String issuer = "https://identity.example.test/realm-a";
		String subject = "subject-" + UUID.randomUUID();

		Player created = playerRepository.createOrGet(issuer, subject, null);

		assertThat(created.playerId()).isNotNull();
		assertThat(created.displayName()).isNull();
		assertThat(created.createdAt()).isNotNull();
		assertThat(created.updatedAt()).isNotNull();
		assertThat(playerRepository.findByOidcIdentity(issuer, subject)).contains(created);
		assertThat(jdbcTemplate.queryForObject("""
				SELECT count(*) FROM information_schema.columns
				WHERE table_schema = 'player_service' AND table_name = 'players'
				""", Integer.class)).isEqualTo(6);
		assertThat(jdbcTemplate.queryForObject("""
				SELECT pg_get_userbyid(nspowner)
				FROM pg_namespace WHERE nspname = 'player_service'
				""", String.class)).isEqualTo(MIGRATION_USER);
		assertThat(jdbcTemplate.queryForObject("""
				SELECT pg_get_userbyid(relowner)
				FROM pg_class WHERE relname = 'flyway_schema_history'
				""", String.class)).isEqualTo(MIGRATION_USER);
		assertThat(jdbcTemplate.queryForObject("""
				SELECT pg_get_userbyid(relowner)
				FROM pg_class
				WHERE relname = 'players' AND relnamespace = 'player_service'::regnamespace
				""", String.class)).isEqualTo(MIGRATION_USER);

		assertThatThrownBy(() -> jdbcTemplate.update("""
				INSERT INTO player_service.players (player_id, oidc_issuer, oidc_subject)
				VALUES (?, ' ', 'invalid-subject')
				""", UUID.randomUUID())).isInstanceOf(DataAccessException.class);
	}

	@Test
	void migrationRoleCannotCreateAnUnrelatedSchema() throws SQLException {
		try (Connection connection = DriverManager.getConnection(
				POSTGRES.getJdbcUrl(), MIGRATION_USER, MIGRATION_PASSWORD);
				Statement statement = connection.createStatement()) {
			assertThatThrownBy(() -> statement.execute("CREATE SCHEMA unrelated_schema"))
					.isInstanceOf(SQLException.class)
						.satisfies(error -> assertThat(((SQLException) error).getSQLState()).isEqualTo("42501"));
		}
	}

	@Test
	void retryReturnsSamePlayerAndDoesNotOverwriteDisplayName() {
		String issuer = "https://identity.example.test/realm-b";
		String subject = "subject-" + UUID.randomUUID();

		Player first = playerRepository.createOrGet(issuer, subject, "Original name");
		Player retry = playerRepository.createOrGet(issuer, subject, "Replacement name");

		assertThat(retry.playerId()).isEqualTo(first.playerId());
		assertThat(retry.displayName()).isEqualTo("Original name");
		assertThat(retry.createdAt()).isEqualTo(first.createdAt());
		assertThat(retry.updatedAt()).isEqualTo(first.updatedAt());
	}

	@Test
	void sameSubjectFromDifferentIssuersCreatesDifferentPlayers() {
		String subject = "shared-subject-" + UUID.randomUUID();

		Player firstIssuer = playerRepository.createOrGet("https://issuer-one.example.test", subject, "One");
		Player secondIssuer = playerRepository.createOrGet("https://issuer-two.example.test", subject, "Two");

		assertThat(firstIssuer.playerId()).isNotEqualTo(secondIssuer.playerId());
		assertThat(firstIssuer.oidcSubject()).isEqualTo(secondIssuer.oidcSubject());
	}

	@Test
	void runtimeRoleCannotUpdateDeleteOrRunDdl() {
		Player player = playerRepository.createOrGet(
				"https://identity.example.test/permissions", "subject-" + UUID.randomUUID(), "Protected name");

		assertThatThrownBy(() -> jdbcTemplate.update("""
				UPDATE player_service.players SET display_name = 'changed' WHERE player_id = ?
				""", player.playerId())).isInstanceOf(DataAccessException.class);
		assertThatThrownBy(() -> jdbcTemplate.update(
				"DELETE FROM player_service.players WHERE player_id = ?", player.playerId()))
				.isInstanceOf(DataAccessException.class);
		assertThatThrownBy(() -> jdbcTemplate.execute(
				"CREATE TABLE player_service.runtime_created (id INTEGER)"))
				.isInstanceOf(DataAccessException.class);
		assertThatThrownBy(() -> jdbcTemplate.execute(
				"CREATE TEMP TABLE runtime_temporary (id INTEGER)"))
				.isInstanceOf(DataAccessException.class);
		assertThat(playerRepository.findByOidcIdentity(player.oidcIssuer(), player.oidcSubject()))
				.map(Player::displayName).contains("Protected name");
	}
    @Test
    void stateStartsAtZeroCharterIsImmutableAndStandingIsProtected() {
        Player player = playerRepository.createOrGet("https://state.example", UUID.randomUUID().toString(), null);
        states.initialize(player.playerId());
        states.initialize(player.playerId());
        assertThat(states.find(player.playerId()).orElseThrow().standing()).isEqualTo("0");
        assertThat(states.find(player.playerId()).orElseThrow().rank()).isEqualTo(1);
        assertThat(states.selectCharter(player.playerId(), it.unipi.monstertamers.playerservice.player.domain.Charter.DROVER)).isTrue();
        assertThat(states.selectCharter(player.playerId(), it.unipi.monstertamers.playerservice.player.domain.Charter.MEDIATOR)).isFalse();
        assertThat(states.find(player.playerId()).orElseThrow().charter()).isEqualTo(it.unipi.monstertamers.playerservice.player.domain.Charter.DROVER);
        assertThatThrownBy(() -> jdbcTemplate.update("UPDATE player_service.player_state SET standing = 100 WHERE player_id = ?", player.playerId())).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbcTemplate.update("INSERT INTO player_service.player_state (player_id, standing) VALUES (?,100)", UUID.randomUUID())).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbcTemplate.update("DELETE FROM player_service.player_state WHERE player_id = ?", player.playerId())).isInstanceOf(DataAccessException.class);
    }

    @Test
    void concurrentCharterSelectionsHaveExactlyOneWinner() throws Exception {
        Player player = playerRepository.createOrGet("https://concurrent-state.example", UUID.randomUUID().toString(), null);
        states.initialize(player.playerId());
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var start = new java.util.concurrent.CountDownLatch(1);
            var first = executor.submit(() -> { start.await(); return states.selectCharter(player.playerId(), it.unipi.monstertamers.playerservice.player.domain.Charter.DROVER); });
            var second = executor.submit(() -> { start.await(); return states.selectCharter(player.playerId(), it.unipi.monstertamers.playerservice.player.domain.Charter.MEDIATOR); });
            start.countDown();
            assertThat(java.util.List.of(first.get(), second.get())).containsExactlyInAnyOrder(true, false);
        }
    }

    @Test
    void concurrentProvisioningHasOneStableIdentity() throws Exception {
        String subject = UUID.randomUUID().toString();
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(8)) {
            var start = new java.util.concurrent.CountDownLatch(1);
            var futures = new java.util.ArrayList<java.util.concurrent.Future<Player>>();
            for (int i = 0; i < 8; i++) futures.add(executor.submit(() -> { start.await(); return playerRepository.createOrGet("https://parallel.example", subject, "Original"); }));
            start.countDown();
            var ids = new java.util.HashSet<UUID>();
            for (var future : futures) ids.add(future.get().playerId());
            assertThat(ids).hasSize(1);
            assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM player_service.players WHERE oidc_issuer = ? AND oidc_subject = ?", Integer.class, "https://parallel.example", subject)).isEqualTo(1);
        }
    }

    @Test
    void selectionReplayConflictAccountIsolationAndInitializationNeverResetProgress() throws Exception {
        String issuer = "https://state-isolation.example";
        String subject = UUID.randomUUID().toString();
        Player player = playerRepository.createOrGet(issuer, subject, null);
        states.initialize(player.playerId());
        try (Connection connection = DriverManager.getConnection(POSTGRES.getJdbcUrl(), MIGRATION_USER, MIGRATION_PASSWORD);
             var statement = connection.prepareStatement("UPDATE player_service.player_state SET standing = 120 WHERE player_id = ?")) {
            statement.setObject(1, player.playerId()); statement.executeUpdate();
        }
        states.initialize(player.playerId());
        assertThat(stateService.read(issuer, subject).standing()).isEqualTo("120");
        assertThat(stateService.read(issuer, subject).rank()).isEqualTo(3);
        assertThat(stateService.select(issuer, subject, it.unipi.monstertamers.playerservice.player.domain.Charter.WAYFINDER).created()).isTrue();
        assertThat(stateService.select(issuer, subject, it.unipi.monstertamers.playerservice.player.domain.Charter.WAYFINDER).created()).isFalse();
        assertThatThrownBy(() -> stateService.select(issuer, subject, it.unipi.monstertamers.playerservice.player.domain.Charter.MEDIATOR))
            .isInstanceOf(org.springframework.web.server.ResponseStatusException.class)
            .satisfies(error -> assertThat(((org.springframework.web.server.ResponseStatusException) error).getStatusCode().value()).isEqualTo(409));
        String other = UUID.randomUUID().toString();
        Player otherPlayer = playerRepository.createOrGet(issuer, other, null);
        states.initialize(otherPlayer.playerId());
        assertThat(stateService.read(issuer, other).charter()).isNull();
        assertThat(stateService.read(issuer, other).standing()).isEqualTo("0");
        assertThat(stateService.select(issuer, other, it.unipi.monstertamers.playerservice.player.domain.Charter.MEDIATOR).created()).isTrue();
        assertThat(stateService.read(issuer, subject).charter()).isEqualTo(it.unipi.monstertamers.playerservice.player.domain.Charter.WAYFINDER);
        assertThatThrownBy(() -> jdbcTemplate.update("UPDATE player_service.player_state SET player_id = ? WHERE player_id = ?", UUID.randomUUID(), player.playerId())).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbcTemplate.execute("ALTER TABLE player_service.player_state ADD COLUMN unauthorized INTEGER")).isInstanceOf(DataAccessException.class);
    }

}
