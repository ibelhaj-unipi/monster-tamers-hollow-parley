import json
import os
import subprocess
import tempfile
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[3]
COMPOSE = [
    "docker", "compose", "-f", "compose.yaml", "-f", "compose.backend.yaml", "-f", "compose.encounter.yaml",
    "--env-file", ".env.example",
]


def render(env_file=".env.backend.example", environment=None):
    return subprocess.run(
        [*COMPOSE, "--env-file", env_file, "config", "--format", "json"],
        cwd=ROOT, env=environment, check=True, capture_output=True, text=True,
    )


class EncounterComposeConfigurationTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.config = json.loads(render().stdout)
        cls.services = cls.config["services"]
        cls.db = cls.services["encounter-postgres"]
        cls.job = cls.services["encounter-migrator"]
        cls.app = cls.services["encounter-service"]

    def test_overlay_adds_the_three_encounter_services_without_touching_existing_ones(self):
        self.assertTrue({"encounter-postgres", "encounter-migrator", "encounter-service"} <= set(self.services))
        base = json.loads(subprocess.run(
            [*COMPOSE[:6], "--env-file", ".env.example", "--env-file", ".env.backend.example",
             "config", "--format", "json"],
            cwd=ROOT, check=True, capture_output=True, text=True).stdout)["services"]
        self.assertEqual({"player-postgres", "player-migrator", "player-service", "collection-postgres",
                          "collection-migrator", "collection-service", "gateway", "keycloak"}, set(base))
        for name, service in base.items():
            self.assertEqual(service, self.services[name], name)

    def test_only_gateway_publishes_https_on_loopback(self):
        for name, service in self.services.items():
            with self.subTest(service=name):
                if name == "gateway":
                    self.assertEqual(1, len(service["ports"]))
                    port = service["ports"][0]
                    self.assertEqual("127.0.0.1", port["host_ip"])
                    self.assertEqual("8444", str(port["published"]))
                    self.assertEqual(8443, port["target"])
                    self.assertEqual("tcp", port["protocol"])
                else:
                    self.assertNotIn("ports", service)

    def test_database_and_migrator_live_only_on_the_internal_encounter_network(self):
        self.assertTrue(self.config["networks"]["encounter-data"]["internal"])
        self.assertEqual({"encounter-data"}, set(self.db["networks"]))
        self.assertEqual({"encounter-data"}, set(self.job["networks"]))
        self.assertEqual({"encounter-data", "backend"}, set(self.app["networks"]))
        for other in ("player-postgres", "collection-postgres"):
            self.assertNotIn("encounter-data", self.services[other]["networks"])
        volumes = self.db["volumes"]
        self.assertEqual("encounter-postgres-data", next(v["source"] for v in volumes if v["type"] == "volume"))
        init = next(v for v in volumes if v["type"] == "bind")
        self.assertTrue(init["read_only"])
        self.assertTrue(Path(init["source"]).as_posix().endswith("services/encounter-service/db/encounter-init.sql"))

    def test_migration_order_and_process_hardening(self):
        self.assertEqual("service_healthy", self.job["depends_on"]["encounter-postgres"]["condition"])
        self.assertEqual("service_completed_successfully", self.app["depends_on"]["encounter-migrator"]["condition"])
        self.assertEqual("service_healthy", self.app["depends_on"]["encounter-postgres"]["condition"])
        self.assertEqual("no", self.job["restart"])
        self.assertEqual("unless-stopped", self.app["restart"])
        self.assertEqual(self.job["image"], self.app["image"])
        self.assertEqual(self.job["build"]["context"], self.app["build"]["context"])
        self.assertIn("it.unipi.monstertamers.encounterservice.EncounterMigrationCommand", " ".join(self.job["entrypoint"]))
        self.assertIn("/app/encounter-service.jar", self.job["entrypoint"])
        for process in (self.app, self.job):
            self.assertEqual("10001:10001", process["user"])
            self.assertTrue(process["read_only"])
            self.assertEqual(["ALL"], process["cap_drop"])
            self.assertIn("no-new-privileges:true", process["security_opt"])

    def test_database_credentials_are_separated_by_role(self):
        job, app, db = self.job["environment"], self.app["environment"], self.db["environment"]
        self.assertIn("ENCOUNTER_DB_MIGRATION_PASSWORD", job)
        self.assertIn("ENCOUNTER_DB_RUNTIME_PASSWORD", app)
        self.assertNotIn("ENCOUNTER_DB_MIGRATION_PASSWORD", app)
        self.assertNotIn("ENCOUNTER_DB_RUNTIME_PASSWORD", job)
        for environment in (app, job):
            self.assertNotIn("ENCOUNTER_DB_ADMIN_PASSWORD", environment)
            self.assertNotIn("POSTGRES_PASSWORD", environment)
        self.assertEqual({"ENCOUNTER_DB_MIGRATION_PASSWORD", "ENCOUNTER_DB_RUNTIME_PASSWORD", "POSTGRES_PASSWORD"},
                         {key for key in db if key.endswith("PASSWORD")})
        passwords = {db["POSTGRES_PASSWORD"], db["ENCOUNTER_DB_MIGRATION_PASSWORD"], db["ENCOUNTER_DB_RUNTIME_PASSWORD"]}
        users = {db["POSTGRES_USER"], db["ENCOUNTER_DB_MIGRATION_USER"], db["ENCOUNTER_DB_RUNTIME_USER"]}
        self.assertEqual(3, len(passwords))
        self.assertEqual(3, len(users))
        self.assertEqual(db["ENCOUNTER_DB_RUNTIME_USER"], app["ENCOUNTER_DB_RUNTIME_USER"])
        self.assertEqual(db["ENCOUNTER_DB_MIGRATION_USER"], job["ENCOUNTER_DB_MIGRATION_USER"])
        self.assertTrue(app["ENCOUNTER_DB_URL"].startswith("jdbc:postgresql://encounter-postgres:5432/"))
        self.assertEqual(app["ENCOUNTER_DB_URL"], job["ENCOUNTER_DB_URL"])

    def test_encounter_does_not_reuse_player_or_collection_credentials(self):
        for key in list(self.app["environment"]) + list(self.job["environment"]):
            self.assertFalse(key.startswith(("PLAYER_DB", "COLLECTION_DB")), key)
        encounter_secrets = {value for key, value in self.db["environment"].items() if key.endswith("PASSWORD")}
        for other in ("player-postgres", "collection-postgres"):
            other_secrets = {v for k, v in self.services[other]["environment"].items() if k.endswith("PASSWORD")}
            self.assertFalse(encounter_secrets & other_secrets)

    def test_tls_and_service_token_mounts_are_read_only_and_not_created_on_demand(self):
        targets = {mount["target"] for mount in self.app["volumes"]}
        self.assertEqual({"/run/tls/server.pem", "/run/tls/server.key", "/run/tls/collection.pem",
                          "/run/tls/player.pem", "/run/encounter-auth"}, targets)
        for mount in self.app["volumes"]:
            self.assertTrue(mount["read_only"])
            self.assertFalse(mount.get("bind", {}).get("create_host_path", False))
        probe = self.app["healthcheck"]["test"][1]
        self.assertIn("-verify_hostname encounter-service", probe)
        self.assertIn("-verify_return_error", probe)
        environment = self.app["environment"]
        self.assertEqual("true", environment["SERVER_SSL_ENABLED"])
        self.assertTrue(environment["ENCOUNTER_OIDC_JWK_SET_URI"].startswith("https://"))
        self.assertEqual("https://collection-service:8443", environment["ENCOUNTER_COLLECTION_ORIGIN"])
        self.assertEqual("https://player-service:8443", environment["ENCOUNTER_PLAYER_ORIGIN"])
        # The Encounter token directory is not shared with the Player starter flow.
        self.assertNotIn("/run/player-starter-auth", targets)

    def test_missing_required_inputs_fail_compose_resolution(self):
        example = (ROOT / ".env.backend.example").read_text().splitlines()
        with tempfile.TemporaryDirectory() as directory:
            env_file = Path(directory) / "backend.env"
            for missing in ("ENCOUNTER_DB_RUNTIME_PASSWORD", "ENCOUNTER_DB_MIGRATION_PASSWORD",
                            "ENCOUNTER_TLS_PRIVATE_KEY_FILE", "ENCOUNTER_TOKEN_DIRECTORY", "ENCOUNTER_OIDC_AUDIENCE"):
                with self.subTest(variable=missing):
                    env_file.write_text("\n".join(row for row in example if not row.startswith(f"{missing}=")))
                    environment = os.environ.copy()
                    environment.pop(missing, None)
                    result = subprocess.run(
                        [*COMPOSE, "--env-file", str(env_file), "config", "--quiet"],
                        cwd=ROOT, env=environment, capture_output=True, text=True,
                    )
                    self.assertNotEqual(0, result.returncode)
                    self.assertIn(missing, result.stderr)


if __name__ == "__main__":
    unittest.main()
