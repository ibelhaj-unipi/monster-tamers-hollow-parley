package it.unipi.monstertamers.encounterservice;

import java.io.PrintStream;
import java.util.Map;

import org.flywaydb.core.Flyway;

/** One-shot migrator: the application itself never runs Flyway and never holds migration credentials. */
public final class EncounterMigrationCommand {

	private EncounterMigrationCommand() {
	}

	public static void main(String[] args) {
		System.exit(run(System.getenv(), System.err));
	}

	static int run(Map<String, String> environment, PrintStream errorOutput) {
		try {
			String url = required(environment, "ENCOUNTER_DB_URL");
			String username = required(environment, "ENCOUNTER_DB_MIGRATION_USER");
			String password = required(environment, "ENCOUNTER_DB_MIGRATION_PASSWORD");
			String runtimeRole = required(environment, "ENCOUNTER_DB_RUNTIME_USER");

			Flyway.configure()
				.dataSource(url, username, password)
				.locations("classpath:db/migration")
				.defaultSchema("encounter_service")
				.schemas("encounter_service")
				.placeholders(Map.of("runtime-role", runtimeRole))
				.load()
				.migrate();
			return 0;
		}
		catch (RuntimeException exception) {
			errorOutput.println("Encounter database migration failed; check configuration and database availability.");
			return 1;
		}
	}

	private static String required(Map<String, String> environment, String name) {
		String value = environment.get(name);
		if (value == null || value.isBlank()) {
			throw new IllegalArgumentException("Required environment variable is missing: " + name);
		}
		return value;
	}

}
