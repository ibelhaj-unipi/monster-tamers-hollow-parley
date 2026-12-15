package it.unipi.monstertamers.encounterservice;

import java.nio.file.Path;

import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;
import org.testcontainers.utility.DockerImageName;

/** PostgreSQL fixture bootstrapped with the real db/encounter-init.sql (roles and schema) exactly like compose. */
final class EncounterPostgres {

	static final String BOOTSTRAP_USER = "encounter_bootstrap";
	static final String BOOTSTRAP_PASSWORD = "bootstrap-test-password";
	static final String MIGRATION_USER = "encounter_migrator";
	static final String MIGRATION_PASSWORD = "migration-test-password";
	static final String RUNTIME_USER = "encounter_runtime";
	static final String RUNTIME_PASSWORD = "runtime-test-password";

	private EncounterPostgres() {
	}

	@SuppressWarnings("resource")
	static PostgreSQLContainer create(String database) {
		return new PostgreSQLContainer(DockerImageName.parse("postgres@sha256:029660641a0cfc575b14f336ba448fb8a75fd595d42e1fa316b9fb4378742297")
			.asCompatibleSubstituteFor("postgres"))
			.withDatabaseName(database)
			.withUsername(BOOTSTRAP_USER)
			.withPassword(BOOTSTRAP_PASSWORD)
			.withEnv("ENCOUNTER_DB_MIGRATION_USER", MIGRATION_USER)
			.withEnv("ENCOUNTER_DB_MIGRATION_PASSWORD", MIGRATION_PASSWORD)
			.withEnv("ENCOUNTER_DB_RUNTIME_USER", RUNTIME_USER)
			.withEnv("ENCOUNTER_DB_RUNTIME_PASSWORD", RUNTIME_PASSWORD)
			.withCopyFileToContainer(MountableFile.forHostPath(
					Path.of(System.getProperty("user.dir")).resolve("db/encounter-init.sql").toAbsolutePath(), 0644),
					"/docker-entrypoint-initdb.d/10-encounter-roles.sql");
	}

}
