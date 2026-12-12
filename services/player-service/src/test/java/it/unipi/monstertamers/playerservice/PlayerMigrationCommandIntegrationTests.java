package it.unipi.monstertamers.playerservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.MountableFile;

@Testcontainers
class PlayerMigrationCommandIntegrationTests {

	private static final String DATABASE_NAME = "player_migration_test";
	private static final String BOOTSTRAP_USER = "player_bootstrap";
	private static final String BOOTSTRAP_PASSWORD = "bootstrap-test-password";
	private static final String MIGRATION_USER = "player_migrator";
	private static final String MIGRATION_PASSWORD = "migration-test-password";
	private static final String RUNTIME_USER = "player_runtime";
	private static final String RUNTIME_PASSWORD = "runtime-test-password";

	@SuppressWarnings("resource")
	@Container
	static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine")
			.withDatabaseName(DATABASE_NAME)
			.withUsername(BOOTSTRAP_USER)
			.withPassword(BOOTSTRAP_PASSWORD)
			.withEnv("PLAYER_DB_MIGRATION_USER", MIGRATION_USER)
			.withEnv("PLAYER_DB_MIGRATION_PASSWORD", MIGRATION_PASSWORD)
			.withEnv("PLAYER_DB_RUNTIME_USER", RUNTIME_USER)
			.withEnv("PLAYER_DB_RUNTIME_PASSWORD", RUNTIME_PASSWORD)
			.withCopyFileToContainer(
					MountableFile.forHostPath(repositoryRoot().resolve("infrastructure/postgres/player-init.sql"), 0644),
					"/docker-entrypoint-initdb.d/10-player-roles.sql");

	@Test
	void migrationIsRepeatableAndRolesAreRestricted() throws Exception {
		Map<String, String> migrationEnvironment = Map.of(
				"PLAYER_DB_URL", POSTGRES.getJdbcUrl(),
				"PLAYER_DB_MIGRATION_USER", MIGRATION_USER,
				"PLAYER_DB_MIGRATION_PASSWORD", MIGRATION_PASSWORD,
				"PLAYER_DB_RUNTIME_USER", RUNTIME_USER);

		org.flywaydb.core.Flyway.configure()
            .dataSource(POSTGRES.getJdbcUrl(), MIGRATION_USER, MIGRATION_PASSWORD)
            .locations("classpath:db/migration").defaultSchema("player_service").schemas("player_service")
            .placeholders(Map.of("runtime-role", RUNTIME_USER)).target("1").load().migrate();
        UUID existingPlayer = UUID.randomUUID();
        try (Connection connection = runtimeConnection();
             var insert = connection.prepareStatement("INSERT INTO player_service.players (player_id, oidc_issuer, oidc_subject) VALUES (?, 'https://upgrade.example', 'existing')")) {
            insert.setObject(1, existingPlayer); insert.executeUpdate();
        }
		assertThat(PlayerMigrationCommand.run(migrationEnvironment, System.err)).isZero();
		assertThat(PlayerMigrationCommand.run(migrationEnvironment, System.err)).isZero();

		assertThat(queryString("SELECT pg_get_userbyid(nspowner) FROM pg_namespace WHERE nspname = 'player_service'"))
				.isEqualTo(MIGRATION_USER);
		assertThat(queryString("""
				SELECT pg_get_userbyid(relowner)
				FROM pg_class WHERE relname = 'players' AND relnamespace = 'player_service'::regnamespace
				""")).isEqualTo(MIGRATION_USER);
		assertThat(queryString("""
				SELECT pg_get_userbyid(relowner)
				FROM pg_class WHERE relname = 'flyway_schema_history'
				""")).isEqualTo(MIGRATION_USER);
		assertThat(queryLong("SELECT count(*) FROM player_service.flyway_schema_history")).isEqualTo(3L);
        assertThat(queryLong("SELECT count(*) FROM player_service.player_state WHERE player_id = '" + existingPlayer + "' AND standing = 0 AND charter IS NULL")).isEqualTo(1L);

		assertThat(queryLong("SELECT count(*) FROM pg_namespace WHERE nspname = 'unrelated_schema'")).isZero();
		assertRoleCannotCreateRolesOrDatabases();

		UUID playerId = UUID.randomUUID();
		try (Connection connection = runtimeConnection();
				PreparedStatement insert = connection.prepareStatement("""
						INSERT INTO player_service.players (player_id, oidc_issuer, oidc_subject)
						VALUES (?, 'https://identity.example.test', ?)
						""")) {
			insert.setObject(1, playerId);
			insert.setString(2, "subject-" + playerId);
			assertThat(insert.executeUpdate()).isEqualTo(1);
			try (PreparedStatement select = connection.prepareStatement(
					"SELECT count(*) FROM player_service.players WHERE player_id = ?")) {
				select.setObject(1, playerId);
				try (ResultSet result = select.executeQuery()) {
					assertThat(result.next()).isTrue();
					assertThat(result.getInt(1)).isEqualTo(1);
				}
			}
		}

		assertRuntimeStatementDenied("UPDATE player_service.players SET display_name = 'changed'");
		assertRuntimeStatementDenied("DELETE FROM player_service.players");
		assertRuntimeStatementDenied("TRUNCATE player_service.players");
		assertRuntimeStatementDenied("CREATE TABLE player_service.runtime_created (id INTEGER)");
		assertRuntimeStatementDenied("CREATE SCHEMA unrelated_schema");
		assertRuntimeStatementDenied("CREATE TEMP TABLE runtime_temporary (id INTEGER)");
	}

	@Test
	void missingConfigurationFailsWithoutEchoingPasswordValues() {
		String sentinelPassword = "sentinel-password-must-not-be-printed";
		ByteArrayOutputStream errorBytes = new ByteArrayOutputStream();
		int exitCode;
		try (PrintStream errorOutput = new PrintStream(errorBytes)) {
			exitCode = PlayerMigrationCommand.run(Map.of("PLAYER_DB_MIGRATION_PASSWORD", sentinelPassword), errorOutput);
		}

		assertThat(exitCode).isEqualTo(1);
		assertThat(errorBytes.toString()).contains("Player database migration failed");
		assertThat(errorBytes.toString()).doesNotContain(sentinelPassword);
	}

	private static Path repositoryRoot() {
		return Path.of(System.getProperty("user.dir")).resolve("../..").normalize().toAbsolutePath();
	}

	private static String queryString(String sql) throws SQLException {
		try (Connection connection = adminConnection();
				Statement statement = connection.createStatement();
				ResultSet result = statement.executeQuery(sql)) {
			assertThat(result.next()).isTrue();
			return result.getString(1);
		}
	}

	private static long queryLong(String sql) throws SQLException {
		try (Connection connection = adminConnection();
				Statement statement = connection.createStatement();
				ResultSet result = statement.executeQuery(sql)) {
			assertThat(result.next()).isTrue();
			return result.getLong(1);
		}
	}

	private static void assertRoleCannotCreateRolesOrDatabases() throws SQLException {
		try (Connection connection = migrationConnection();
				Statement statement = connection.createStatement()) {
			assertThatThrownBy(() -> statement.execute("CREATE ROLE migration_created_role"))
					.isInstanceOf(SQLException.class);
			assertThatThrownBy(() -> statement.execute("CREATE DATABASE migration_created_database"))
					.isInstanceOf(SQLException.class);
		assertThatThrownBy(() -> statement.execute("CREATE SCHEMA unrelated_schema"))
					.isInstanceOf(SQLException.class);
		}
	}

	private static void assertRuntimeStatementDenied(String sql) {
		assertThatThrownBy(() -> {
			try (Connection connection = runtimeConnection(); Statement statement = connection.createStatement()) {
				statement.execute(sql);
			}
		}).isInstanceOf(SQLException.class);
	}

	private static Connection adminConnection() throws SQLException {
		return DriverManager.getConnection(POSTGRES.getJdbcUrl(), BOOTSTRAP_USER, BOOTSTRAP_PASSWORD);
	}

	private static Connection migrationConnection() throws SQLException {
		return DriverManager.getConnection(POSTGRES.getJdbcUrl(), MIGRATION_USER, MIGRATION_PASSWORD);
	}

	private static Connection runtimeConnection() throws SQLException {
		return DriverManager.getConnection(POSTGRES.getJdbcUrl(), RUNTIME_USER, RUNTIME_PASSWORD);
	}

}