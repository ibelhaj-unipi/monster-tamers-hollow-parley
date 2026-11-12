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
					MountableFile.forHostPath(initScript()),
					"/docker-entrypoint-initdb.d/10-collection-roles.sql");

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
		assertThat(queryLong("SELECT count(*) FROM collection_service.flyway_schema_history")).isEqualTo(3L);
		assertThat(queryLong("SELECT count(*) FROM collection_service.species")).isEqualTo(10L);
		assertRoleCannotCreateRolesOrDatabases();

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
		assertRuntimeStatementDenied("UPDATE collection_service.owned_monster SET bond = 99 WHERE id = '" + ownedId + "'");
		assertRuntimeStatementDenied("INSERT INTO collection_service.owned_monster (id, player_id, species_id, bond, obtained_source) VALUES ('20000000-0000-4000-8000-000000000001', '" + playerId + "', '" + speciesId + "', 1, 'STARTER')");

		assertRuntimeStatementDenied("INSERT INTO collection_service.species (id, name, description, image_reference, force, cunning, empathy) VALUES ('20000000-0000-4000-8000-000000000001', 'Extra', 'No', 'catalogue/extra.png', 1, 1, 1)");
		assertRuntimeStatementDenied("DELETE FROM collection_service.species");
		assertRuntimeStatementDenied("CREATE TABLE collection_service.runtime_created (id INTEGER)");
		assertRuntimeStatementDenied("CREATE SCHEMA unrelated_schema");
		assertRuntimeStatementDenied("CREATE TEMP TABLE runtime_temporary (id INTEGER)");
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
