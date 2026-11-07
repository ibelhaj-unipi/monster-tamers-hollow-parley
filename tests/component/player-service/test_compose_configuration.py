import json
import subprocess
import unittest
from pathlib import Path


REPOSITORY_ROOT = Path(__file__).resolve().parents[3]


class PlayerServiceComposeConfigurationTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        result = subprocess.run(
            ["docker", "compose", "--env-file", ".env.example", "config", "--format", "json"],
            cwd=REPOSITORY_ROOT,
            check=True,
            capture_output=True,
            text=True,
        )
        cls.configuration = json.loads(result.stdout)

    def test_player_services_and_database_are_defined_without_host_ports(self):
        services = self.configuration["services"]
        self.assertEqual({"player-postgres", "player-migrator", "player-service"}, set(services))
        self.assertNotIn("ports", services["player-postgres"])
        self.assertNotIn("ports", services["player-service"])
        self.assertNotIn("ports", services["player-migrator"])
        self.assertIn("pg_isready -h 127.0.0.1", services["player-postgres"]["healthcheck"]["test"][1])

    def test_database_credentials_are_isolated_between_migrator_and_application(self):
        services = self.configuration["services"]
        database_environment = services["player-postgres"]["environment"]
        application_environment = services["player-service"]["environment"]
        migrator_environment = services["player-migrator"]["environment"]

        for key in ("POSTGRES_USER", "POSTGRES_PASSWORD"):
            self.assertIn(key, database_environment)
            self.assertNotIn(key, application_environment)
            self.assertNotIn(key, migrator_environment)
        self.assertNotIn("PLAYER_DB_ADMIN_USER", application_environment)
        self.assertNotIn("PLAYER_DB_ADMIN_PASSWORD", application_environment)
        self.assertNotIn("PLAYER_DB_MIGRATION_USER", application_environment)
        self.assertNotIn("PLAYER_DB_MIGRATION_PASSWORD", application_environment)
        self.assertNotIn("PLAYER_DB_RUNTIME_PASSWORD", migrator_environment)
        self.assertNotIn("PLAYER_OIDC_ISSUER", migrator_environment)
        self.assertNotIn("PLAYER_OIDC_JWK_SET_URI", migrator_environment)
        self.assertNotIn("PLAYER_OIDC_AUDIENCE", migrator_environment)
        self.assertEqual(
            {
                "PLAYER_DB_URL",
                "PLAYER_DB_MIGRATION_USER",
                "PLAYER_DB_MIGRATION_PASSWORD",
                "PLAYER_DB_RUNTIME_USER",
            },
            set(migrator_environment),
        )
        self.assertEqual(
            {
                "PLAYER_DB_URL",
                "PLAYER_DB_RUNTIME_USER",
                "PLAYER_DB_RUNTIME_PASSWORD",
                "PLAYER_OIDC_ISSUER",
                "PLAYER_OIDC_JWK_SET_URI",
                "PLAYER_OIDC_AUDIENCE",
            },
            set(application_environment),
        )
        for key in ("PLAYER_DB_RUNTIME_USER", "PLAYER_DB_RUNTIME_PASSWORD"):
            self.assertIn(key, application_environment)
        for key in ("PLAYER_DB_URL", "PLAYER_DB_MIGRATION_USER", "PLAYER_DB_MIGRATION_PASSWORD", "PLAYER_DB_RUNTIME_USER"):
            self.assertIn(key, migrator_environment)

    def test_image_build_volume_identity_and_hardening_are_preserved(self):
        services = self.configuration["services"]
        self.assertEqual(
            "postgres:16.10-alpine3.22@sha256:029660641a0cfc575b14f336ba448fb8a75fd595d42e1fa316b9fb4378742297",
            services["player-postgres"]["image"],
        )
        self.assertEqual("postgres", services["player-postgres"]["user"])
        self.assertEqual("10001:10001", services["player-service"]["user"])
        self.assertEqual("10001:10001", services["player-migrator"]["user"])
        self.assertEqual(services["player-service"]["image"], services["player-migrator"]["image"])
        self.assertEqual(services["player-service"]["build"], services["player-migrator"]["build"])
        self.assertIn("org.springframework.boot.loader.launch.PropertiesLauncher", services["player-migrator"]["entrypoint"])
        for service_name in ("player-service", "player-migrator"):
            self.assertTrue(services[service_name]["read_only"])
            self.assertEqual(["ALL"], services[service_name]["cap_drop"])
            self.assertIn("no-new-privileges:true", services[service_name]["security_opt"])
        self.assertEqual("player-postgres-data", services["player-postgres"]["volumes"][0]["source"])
        self.assertIn("player-postgres-data", self.configuration["volumes"])

    def test_application_waits_for_successful_migration_and_migrator_waits_for_database(self):
        services = self.configuration["services"]
        self.assertEqual(
            "service_completed_successfully",
            services["player-service"]["depends_on"]["player-migrator"]["condition"],
        )
        self.assertEqual(
            "service_healthy",
            services["player-migrator"]["depends_on"]["player-postgres"]["condition"],
        )
        self.assertEqual("no", services["player-migrator"]["restart"])

    def test_bootstrap_separates_migration_and_runtime_privileges(self):
        bootstrap_sql = (REPOSITORY_ROOT / "infrastructure/postgres/player-init.sql").read_text()
        player_migration = (
            REPOSITORY_ROOT
            / "services/player-service/src/main/resources/db/migration/V1__create_players.sql"
        ).read_text()

        self.assertIn('CREATE ROLE :"migration_user"', bootstrap_sql)
        self.assertIn('CREATE ROLE :"runtime_user"', bootstrap_sql)
        self.assertIn('GRANT CONNECT ON DATABASE :"database_name" TO :"migration_user"', bootstrap_sql)
        self.assertNotIn('GRANT CONNECT, CREATE ON DATABASE :"database_name" TO :"migration_user"', bootstrap_sql)
        self.assertIn('CREATE SCHEMA player_service AUTHORIZATION :"migration_user"', bootstrap_sql)
        self.assertIn('GRANT CONNECT ON DATABASE :"database_name" TO :"runtime_user"', bootstrap_sql)
        self.assertIn("CREATE SCHEMA player_service AUTHORIZATION player_migrator", (REPOSITORY_ROOT / "services/player-service/src/test/resources/db/init-player-roles.sql").read_text())
        self.assertIn("GRANT SELECT, INSERT ON TABLE player_service.players TO ${runtime-role}", player_migration)
        self.assertNotIn("GRANT UPDATE", player_migration)
        self.assertNotIn("GRANT DELETE", player_migration)


if __name__ == "__main__":
    unittest.main()