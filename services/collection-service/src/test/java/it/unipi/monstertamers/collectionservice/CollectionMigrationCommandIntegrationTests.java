package it.unipi.monstertamers.collectionservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

@Testcontainers
class CollectionMigrationCommandIntegrationTests {

	private static final String POSTGRES_IMAGE =
			"postgres:16.10-alpine3.22@sha256:029660641a0cfc575b14f336ba448fb8a75fd595d42e1fa316b9fb4378742297";
	private static final String DATABASE_NAME = "collection_db";
	private static final String BOOTSTRAP_USER = "collection_bootstrap";
	private static final String BOOTSTRAP_PASSWORD = "bootstrap-test-password";
	private static final String MIGRATION_USER = "collection_migrator";
	private static final String MIGRATION_PASSWORD = "migration-test-password";
	private static final String RUNTIME_USER = "collection_runtime";
	private static final String RUNTIME_PASSWORD = "runtime-test-password";

	@SuppressWarnings("resource")
	@Container
	static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
			DockerImageName.parse(POSTGRES_IMAGE).asCompatibleSubstituteFor("postgres"))
			.withDatabaseName(DATABASE_NAME)
			.withUsername(BOOTSTRAP_USER)
			.withPassword(BOOTSTRAP_PASSWORD)
			.withEnv("COLLECTION_DB_MIGRATION_USER", MIGRATION_USER)
			.withEnv("COLLECTION_DB_MIGRATION_PASSWORD", MIGRATION_PASSWORD)
			.withEnv("COLLECTION_DB_RUNTIME_USER", RUNTIME_USER)
			.withEnv("COLLECTION_DB_RUNTIME_PASSWORD", RUNTIME_PASSWORD)
			.withCopyFileToContainer(
					MountableFile.forHostPath(initScript(), 0644),
					"/docker-entrypoint-initdb.d/10-collection-roles.sql");

	@BeforeEach
	void resetCollectionSchema() throws SQLException {
		try (Connection connection = adminConnection(); Statement statement = connection.createStatement()) {
			statement.execute("DROP SCHEMA IF EXISTS collection_service CASCADE");
			statement.execute("CREATE SCHEMA collection_service AUTHORIZATION " + MIGRATION_USER);
		}
	}

	@Test
	void migrationIsRepeatableAndRuntimeCannotChangeTheSchema() throws Exception {
		Map<String, String> migrationEnvironment = Map.of(
				"COLLECTION_DB_URL", POSTGRES.getJdbcUrl(),
				"COLLECTION_DB_MIGRATION_USER", MIGRATION_USER,
				"COLLECTION_DB_MIGRATION_PASSWORD", MIGRATION_PASSWORD,
				"COLLECTION_DB_RUNTIME_USER", RUNTIME_USER);

		assertThat(CollectionMigrationCommand.run(migrationEnvironment, System.err)).isZero();
		assertThat(CollectionMigrationCommand.run(migrationEnvironment, System.err)).isZero();

		assertThat(queryString("SELECT pg_get_userbyid(nspowner) FROM pg_namespace WHERE nspname = 'collection_service'"))
				.isEqualTo(MIGRATION_USER);
		assertThat(queryString("""
				SELECT pg_get_userbyid(relowner)
				FROM pg_class
				WHERE relname = 'species' AND relnamespace = 'collection_service'::regnamespace
				""")).isEqualTo(MIGRATION_USER);
		assertThat(queryLong("SELECT count(*) FROM collection_service.flyway_schema_history")).isEqualTo(11L);
		assertRuntimeStatementDenied("UPDATE collection_service.team SET player_id = gen_random_uuid()");
		assertRuntimeStatementDenied("UPDATE collection_service.team_member SET position = 1");
		assertThat(queryLong("SELECT count(*) FROM collection_service.species")).isEqualTo(10L);
		assertRoleCannotCreateRolesOrDatabases();
		assertRuntimeStatementDenied("UPDATE collection_service.capture_receipt SET receipt = '{}'::jsonb");
		assertRuntimeStatementDenied("DELETE FROM collection_service.capture_outbox");
		assertRuntimeStatementDenied("DELETE FROM collection_service.team_snapshot");
		assertRuntimeStatementDenied("UPDATE collection_service.owned_monster SET bond = 2");

		UUID playerId = UUID.randomUUID();
		UUID speciesId = UUID.fromString("10000000-0000-4000-8000-000000000001");
		UUID ownedId = UUID.randomUUID();
		try (Connection connection = runtimeConnection();
				var insert = connection.prepareStatement("""
						INSERT INTO collection_service.owned_monster
						    (id, player_id, species_id, bond, obtained_source)
						VALUES (?, ?, ?, 1, 'STARTER')
						""")) {
			insert.setObject(1, ownedId);
			insert.setObject(2, playerId);
			insert.setObject(3, speciesId);
			assertThat(insert.executeUpdate()).isEqualTo(1);
		}
		try (Connection connection = runtimeConnection(); Statement statement = connection.createStatement()) {
			statement.execute("INSERT INTO collection_service.team (id, player_id, name) VALUES "
					+ "('20000000-0000-4000-8000-000000000010', '" + playerId + "', 'first saved team'), "
					+ "('20000000-0000-4000-8000-000000000011', '" + playerId + "', 'second saved team')");
		}
		assertThat(queryLong("SELECT count(*) FROM collection_service.team WHERE player_id = '" + playerId + "'"))
				.isEqualTo(2L);
		assertRuntimeStatementDenied("INSERT INTO collection_service.team (id, player_id, name) VALUES "
				+ "('20000000-0000-4000-8000-000000000012', '" + playerId + "', 'FIRST SAVED TEAM')");
		assertRuntimeStatementDenied("UPDATE collection_service.owned_monster SET bond = 99 WHERE id = '" + ownedId + "'");
		assertRuntimeStatementDenied("INSERT INTO collection_service.owned_monster (id, player_id, species_id, bond, obtained_source) VALUES ('20000000-0000-4000-8000-000000000001', '" + playerId + "', '" + speciesId + "', 1, 'STARTER')");

		assertRuntimeStatementDenied("INSERT INTO collection_service.species (id, name, description, image_reference, force, cunning, empathy) VALUES ('20000000-0000-4000-8000-000000000001', 'Extra', 'No', 'catalogue/extra.png', 1, 1, 1)");
		assertRuntimeStatementDenied("DELETE FROM collection_service.species");
		assertRuntimeStatementDenied("CREATE TABLE collection_service.runtime_created (id INTEGER)");
		assertRuntimeStatementDenied("CREATE SCHEMA unrelated_schema");
		assertRuntimeStatementDenied("CREATE TEMP TABLE runtime_temporary (id INTEGER)");
	}

	@Test
	void upgradesPopulatedVersionTwoWithoutTemporaryTablePrivilege() throws Exception {
		Flyway.configure()
				.dataSource(POSTGRES.getJdbcUrl(), MIGRATION_USER, MIGRATION_PASSWORD)
				.locations("classpath:db/migration")
				.defaultSchema("collection_service")
				.schemas("collection_service")
				.placeholders(Map.of("runtime-role", RUNTIME_USER))
				.target(MigrationVersion.fromVersion("2"))
				.load()
				.migrate();

		UUID playerId = UUID.randomUUID();
		UUID foreignPlayerId = UUID.randomUUID();
		UUID teamId = UUID.randomUUID();
		UUID firstInstance = UUID.fromString("20000000-0000-4000-8000-000000000001");
		UUID duplicateInstance = UUID.fromString("20000000-0000-4000-8000-000000000002");
		UUID foreignInstance = UUID.fromString("20000000-0000-4000-8000-000000000003");
		UUID fourthSlotInstance = UUID.fromString("20000000-0000-4000-8000-000000000004");
		UUID mossgrum = UUID.fromString("10000000-0000-4000-8000-000000000001");
		UUID quillwick = UUID.fromString("10000000-0000-4000-8000-000000000002");
		UUID glimmoth = UUID.fromString("10000000-0000-4000-8000-000000000003");
		try (Connection connection = adminConnection(); Statement statement = connection.createStatement()) {
			statement.execute("INSERT INTO collection_service.owned_monster (id, player_id, species_id, bond, obtained_source, source_reference, obtained_at) VALUES "
					+ "('" + firstInstance + "', '" + playerId + "', '" + mossgrum + "', 0, 'STARTER', 'source-a', '2026-01-01T00:00:00Z'), "
					+ "('" + duplicateInstance + "', '" + playerId + "', '" + mossgrum + "', 4, 'REWARD', 'source-b', '2026-01-02T00:00:00Z'), "
					+ "('" + foreignInstance + "', '" + foreignPlayerId + "', '" + quillwick + "', 3, 'REWARD', 'source-c', '2026-01-02T00:00:00Z'), "
					+ "('" + fourthSlotInstance + "', '" + playerId + "', '" + glimmoth + "', 2, 'REWARD', 'source-d', '2026-01-03T00:00:00Z')");
			statement.execute("INSERT INTO collection_service.team (id, player_id, name) VALUES ('" + teamId + "', '" + playerId + "', 'upgrade team')");
			statement.execute("INSERT INTO collection_service.team_member (team_id, owned_monster_id, position) VALUES "
					+ "('" + teamId + "', '" + firstInstance + "', 1), "
					+ "('" + teamId + "', '" + duplicateInstance + "', 2), "
					+ "('" + teamId + "', '" + foreignInstance + "', 3), "
					+ "('" + teamId + "', '" + fourthSlotInstance + "', 4)");
		}

		Map<String, String> migrationEnvironment = Map.of(
				"COLLECTION_DB_URL", POSTGRES.getJdbcUrl(),
				"COLLECTION_DB_MIGRATION_USER", MIGRATION_USER,
				"COLLECTION_DB_MIGRATION_PASSWORD", MIGRATION_PASSWORD,
				"COLLECTION_DB_RUNTIME_USER", RUNTIME_USER);
		assertThat(CollectionMigrationCommand.run(migrationEnvironment, System.err)).isZero();
		assertThat(CollectionMigrationCommand.run(migrationEnvironment, System.err)).isZero();
		assertThat(queryLong("SELECT count(*) FROM collection_service.owned_monster WHERE player_id = '" + playerId + "' AND species_id = '" + mossgrum + "'")).isEqualTo(1L);
		assertThat(queryLong("SELECT bond FROM collection_service.owned_monster WHERE id = '" + firstInstance + "'")).isEqualTo(4L);
		assertThat(queryLong("SELECT count(*) FROM collection_service.team_member WHERE team_id = '" + teamId + "'")).isEqualTo(1L);
		assertThat(queryLong("SELECT count(*) FROM collection_service.team_member WHERE team_id = '" + teamId + "' AND owned_monster_id = '" + firstInstance + "' AND position = 1")).isEqualTo(1L);
		assertThat(queryLong("SELECT count(*) FROM collection_service.team WHERE id = '" + teamId + "' AND valid AND cardinality(validation_codes) = 0")).isEqualTo(1L);
		assertThat(queryLong("SELECT count(*) FROM collection_service.owned_monster WHERE id = '" + fourthSlotInstance + "'")).isEqualTo(1L);
	}

	@Test
	void missingConfigurationFailsWithoutEchoingPasswordValues() {
		String sentinelPassword = "sentinel-password-must-not-be-printed";
		ByteArrayOutputStream errorBytes = new ByteArrayOutputStream();
		int exitCode;
		try (PrintStream errorOutput = new PrintStream(errorBytes)) {
			exitCode = CollectionMigrationCommand.run(
					Map.of("COLLECTION_DB_MIGRATION_PASSWORD", sentinelPassword), errorOutput);
		}

		assertThat(exitCode).isEqualTo(1);
		assertThat(errorBytes.toString()).contains("Collection database migration failed");
		assertThat(errorBytes.toString()).doesNotContain(sentinelPassword);
	}

	private static Path initScript() {
		Path moduleDir = Path.of(System.getProperty("user.dir"));
		Path direct = moduleDir.resolve("db/collection-init.sql");
		if (Files.exists(direct)) {
			return direct;
		}
		return moduleDir.resolve("services/collection-service/db/collection-init.sql");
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
