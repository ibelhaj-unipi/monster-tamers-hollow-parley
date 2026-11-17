package it.unipi.monstertamers.collectionservice;

import java.io.PrintStream;
import java.util.Map;

import org.flywaydb.core.Flyway;

public final class CollectionMigrationCommand {

	private CollectionMigrationCommand() {
	}

	public static void main(String[] args) {
		System.exit(run(System.getenv(), System.err));
	}

	static int run(Map<String, String> environment, PrintStream errorOutput) {
		try {
			String url = required(environment, "COLLECTION_DB_URL");
			String username = required(environment, "COLLECTION_DB_MIGRATION_USER");
			String password = required(environment, "COLLECTION_DB_MIGRATION_PASSWORD");
			String runtimeRole = required(environment, "COLLECTION_DB_RUNTIME_USER");

			Flyway.configure()
				.dataSource(url, username, password)
				.locations("classpath:db/migration")
				.defaultSchema("collection_service")
				.schemas("collection_service")
				.placeholders(Map.of("runtime-role", runtimeRole))
				.load()
				.migrate();
			return 0;
		}
		catch (RuntimeException exception) {
			errorOutput.println("Collection database migration failed; check configuration and database availability.");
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
