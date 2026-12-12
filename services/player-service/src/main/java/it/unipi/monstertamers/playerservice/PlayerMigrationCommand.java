package it.unipi.monstertamers.playerservice;

import java.io.PrintStream;
import java.util.Map;

import org.flywaydb.core.Flyway;

public final class PlayerMigrationCommand {

	private PlayerMigrationCommand() {
	}

	public static void main(String[] args) {
		System.exit(run(System.getenv(), System.err));
	}

	static int run(Map<String, String> environment, PrintStream errorOutput) {
		try {
			String url = required(environment, "PLAYER_DB_URL");
			String username = required(environment, "PLAYER_DB_MIGRATION_USER");
			String password = required(environment, "PLAYER_DB_MIGRATION_PASSWORD");
			String runtimeRole = required(environment, "PLAYER_DB_RUNTIME_USER");

			it.unipi.monstertamers.playerservice.onboarding.OnboardingMigrations.migrate(Flyway.configure()
				.dataSource(url, username, password)
				.locations("classpath:db/migration")
				.defaultSchema("player_service")
				.schemas("player_service")
				.placeholders(Map.of("runtime-role", runtimeRole))
				.load());
			return 0;
		}
		catch (RuntimeException exception) {
			errorOutput.println("Player database migration failed; check configuration and database availability.");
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
