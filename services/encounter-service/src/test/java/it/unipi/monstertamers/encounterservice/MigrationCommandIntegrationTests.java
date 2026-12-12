package it.unipi.monstertamers.encounterservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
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

@Testcontainers
class MigrationCommandIntegrationTests {

	@Container
	static final PostgreSQLContainer POSTGRES = EncounterPostgres.create("encounter_migration_test");

	@Test
	void migrationIsRepeatableOwnedByMigratorAndRuntimeRoleIsRestricted() throws Exception {
		Map<String, String> environment = Map.of(
				"ENCOUNTER_DB_URL", POSTGRES.getJdbcUrl(),
				"ENCOUNTER_DB_MIGRATION_USER", EncounterPostgres.MIGRATION_USER,
				"ENCOUNTER_DB_MIGRATION_PASSWORD", EncounterPostgres.MIGRATION_PASSWORD,
				"ENCOUNTER_DB_RUNTIME_USER", EncounterPostgres.RUNTIME_USER);

		assertThat(EncounterMigrationCommand.run(environment, System.err)).isZero();
		assertThat(EncounterMigrationCommand.run(environment, System.err)).isZero();

		assertThat(queryString("SELECT pg_get_userbyid(nspowner) FROM pg_namespace WHERE nspname = 'encounter_service'"))
			.isEqualTo(EncounterPostgres.MIGRATION_USER);
		for (String table : new String[] { "sightings", "encounter_operations", "encounters", "settlement_intents",
				"player_bindings", "sighting_requests", "player_result_counters", "flyway_schema_history" }) {
			assertThat(queryString("SELECT pg_get_userbyid(relowner) FROM pg_class WHERE relname = '" + table
					+ "' AND relnamespace = 'encounter_service'::regnamespace")).as(table)
				.isEqualTo(EncounterPostgres.MIGRATION_USER);
		}
		assertThat(queryLong("SELECT count(*) FROM encounter_service.flyway_schema_history")).isEqualTo(1L);
		assertThat(queryString("SELECT indexdef FROM pg_indexes WHERE indexname = 'sightings_one_live_per_player'"))
			.contains("UNIQUE").contains("player_id").contains("OPEN");
		assertThat(queryString("SELECT indexdef FROM pg_indexes WHERE indexname = 'encounter_operations_gameplay_gate'"))
			.contains("UNIQUE").contains("RESOLVING");

		UUID player = UUID.randomUUID();
		try (Connection connection = runtime(); Statement statement = connection.createStatement()) {
			assertThat(statement.executeUpdate("INSERT INTO encounter_service.player_bindings "
					+ "(oidc_issuer, oidc_subject, player_id) VALUES ('https://idp.example', 'subject', '" + player + "')"))
				.isEqualTo(1);
			try (ResultSet rows = statement.executeQuery("SELECT count(*) FROM encounter_service.player_bindings")) {
				assertThat(rows.next()).isTrue();
				assertThat(rows.getInt(1)).isEqualTo(1);
			}
		}
		denied("UPDATE encounter_service.player_bindings SET oidc_subject = 'changed'");
		denied("DELETE FROM encounter_service.player_bindings");
		denied("TRUNCATE encounter_service.sightings");
		denied("INSERT INTO encounter_service.encounters (encounter_id, operation_id, player_id, sighting_id, result_seq, "
				+ "rules_version, content_version, policy_digest, result_digest, tier, wild_species_id, outcome, details) "
				+ "VALUES (gen_random_uuid(), gen_random_uuid(), gen_random_uuid(), gen_random_uuid(), 1, 'v1.0', 'v1.0', "
				+ "repeat('a', 64), repeat('b', 64), 1, gen_random_uuid(), 'ACCORD', '{}')");
		denied("UPDATE encounter_service.encounters SET outcome = 'REBUFF'");
		denied("UPDATE encounter_service.player_result_counters SET last_result_seq = 99");
		denied("CREATE TABLE encounter_service.runtime_created (id INTEGER)");
		denied("CREATE SCHEMA unrelated_schema");
		denied("CREATE TEMP TABLE runtime_temporary (id INTEGER)");
		assertRoleCannotCreateRolesOrDatabases();
	}

	@Test
	void missingConfigurationFailsWithoutEchoingPasswordValues() {
		String sentinel = "sentinel-password-must-not-be-printed";
		ByteArrayOutputStream errors = new ByteArrayOutputStream();
		int exit;
		try (PrintStream output = new PrintStream(errors)) {
			exit = EncounterMigrationCommand.run(Map.of("ENCOUNTER_DB_MIGRATION_PASSWORD", sentinel), output);
		}
		assertThat(exit).isEqualTo(1);
		assertThat(errors.toString()).contains("Encounter database migration failed").doesNotContain(sentinel);
	}

	@Test
	void unreachableDatabaseFailsWithoutEchoingPasswordValues() {
		String sentinel = "another-sentinel-password";
		ByteArrayOutputStream errors = new ByteArrayOutputStream();
		int exit;
		try (PrintStream output = new PrintStream(errors)) {
			exit = EncounterMigrationCommand.run(Map.of(
					"ENCOUNTER_DB_URL", "jdbc:postgresql://127.0.0.1:1/none",
					"ENCOUNTER_DB_MIGRATION_USER", "x",
					"ENCOUNTER_DB_MIGRATION_PASSWORD", sentinel,
					"ENCOUNTER_DB_RUNTIME_USER", "y"), output);
		}
		assertThat(exit).isEqualTo(1);
		assertThat(errors.toString()).doesNotContain(sentinel);
	}

	private static void assertRoleCannotCreateRolesOrDatabases() throws SQLException {
		try (Connection connection = DriverManager.getConnection(POSTGRES.getJdbcUrl(),
				EncounterPostgres.MIGRATION_USER, EncounterPostgres.MIGRATION_PASSWORD);
				Statement statement = connection.createStatement()) {
			assertThatThrownBy(() -> statement.execute("CREATE ROLE migration_created_role"))
				.isInstanceOf(SQLException.class);
			assertThatThrownBy(() -> statement.execute("CREATE DATABASE migration_created_database"))
				.isInstanceOf(SQLException.class);
			assertThatThrownBy(() -> statement.execute("CREATE SCHEMA unrelated_schema")).isInstanceOf(SQLException.class);
		}
	}

	private static void denied(String sql) {
		assertThatThrownBy(() -> {
			try (Connection connection = runtime(); Statement statement = connection.createStatement()) {
				statement.execute(sql);
			}
		}).as(sql).isInstanceOf(SQLException.class);
	}

	private static Connection runtime() throws SQLException {
		return DriverManager.getConnection(POSTGRES.getJdbcUrl(), EncounterPostgres.RUNTIME_USER,
				EncounterPostgres.RUNTIME_PASSWORD);
	}

	private static String queryString(String sql) throws SQLException {
		try (Connection connection = DriverManager.getConnection(POSTGRES.getJdbcUrl(),
				EncounterPostgres.BOOTSTRAP_USER, EncounterPostgres.BOOTSTRAP_PASSWORD);
				Statement statement = connection.createStatement(); ResultSet result = statement.executeQuery(sql)) {
			assertThat(result.next()).isTrue();
			return result.getString(1);
		}
	}

	private static long queryLong(String sql) throws SQLException {
		return Long.parseLong(queryString(sql));
	}

}
