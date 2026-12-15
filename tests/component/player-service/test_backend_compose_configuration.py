import json
import os
import subprocess
import tempfile
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[3]
COMPOSE = (
    ["docker", "compose", "-f", "compose.yaml", "-f", "compose.backend.yaml",
     "--env-file", ".env.example"]
)


class BackendComposeConfigurationTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        result = subprocess.run(
            [*COMPOSE, "--env-file", ".env.backend.example", "config", "--format", "json"],
            cwd=ROOT, check=True, capture_output=True, text=True,
        )
        cls.config = json.loads(result.stdout)
        cls.services = cls.config["services"]

    def test_only_existing_services_are_activated_without_published_ports(self):
        self.assertEqual(
            {f"{name}-{role}" for name in ("player", "collection")
             for role in ("postgres", "migrator", "service")} | {"keycloak", "gateway"},
            set(self.services),
        )
        for name, service in self.services.items():
            if name == "gateway":
                self.assertEqual(
                    [{
                        "host_ip": "127.0.0.1",
                        "target": 8443,
                        "published": "8444",
                        "protocol": "tcp",
                        "mode": "ingress",
                    }],
                    service["ports"],
                )
            else:
                self.assertNotIn("ports", service)

    def test_gateway_and_keycloak_are_private_hardened_and_resolved(self):
        gateway = self.services["gateway"]
        keycloak = self.services["keycloak"]
        gateway_environment = gateway["environment"]

        self.assertEqual({"backend", "gateway-edge"}, set(gateway["networks"]))
        self.assertFalse(self.config["networks"]["gateway-edge"].get("internal", False))
        self.assertEqual({"gateway"}, {name for name, service in self.services.items()
                                     if "gateway-edge" in service["networks"]})
        self.assertEqual({"backend"}, set(keycloak["networks"]))
        self.assertEqual("service_healthy", gateway["depends_on"]["keycloak"]["condition"])
        self.assertEqual("https://localhost:8444/auth/realms/hollow-parley", gateway_environment["GATEWAY_OIDC_ISSUER"])
        self.assertEqual(
            "http://keycloak:8080/auth/realms/hollow-parley/protocol/openid-connect/certs",
            gateway_environment["GATEWAY_OIDC_JWK_SET_URI"],
        )
        self.assertEqual("http://keycloak:8080", gateway_environment["KEYCLOAK_SERVICE_URI"])
        self.assertEqual("/run/tls/player.pem", gateway_environment[
            "SPRING_CLOUD_GATEWAY_SERVER_WEBFLUX_HTTPCLIENT_SSL_TRUSTED_X509_CERTIFICATES_0"
        ])
        self.assertEqual("/run/tls/collection.pem", gateway_environment[
            "SPRING_CLOUD_GATEWAY_SERVER_WEBFLUX_HTTPCLIENT_SSL_TRUSTED_X509_CERTIFICATES_1"
        ])
        self.assertEqual("10001:10001", gateway["user"])
        self.assertEqual("1000:1000", keycloak["user"])
        self.assertTrue(gateway["read_only"])
        # This Keycloak image performs Quarkus augmentation at startup; keep
        # its root filesystem writable until the image is pre-optimized.
        self.assertNotIn("read_only", keycloak)
        for service in (gateway, keycloak):
            self.assertEqual(["ALL"], service["cap_drop"])
            self.assertIn("no-new-privileges:true", service["security_opt"])
        tmpfs_targets = {entry.split(":", 1)[0] for entry in keycloak["tmpfs"]}
        self.assertIn("/opt/keycloak/data", tmpfs_targets)
        self.assertEqual(
            {
                "/run/tls/server.pem",
                "/run/tls/server.key",
                "/run/tls/player.pem",
                "/run/tls/collection.pem",
            },
            {volume["target"] for volume in gateway["volumes"]},
        )
        for volume in gateway["volumes"] + keycloak["volumes"]:
            self.assertTrue(volume["read_only"])
            self.assertFalse(volume.get("bind", {}).get("create_host_path", False))
        self.assertNotIn("PLAYER_TLS_PRIVATE_KEY_FILE", gateway_environment)
        self.assertNotIn("COLLECTION_TLS_PRIVATE_KEY_FILE", gateway_environment)
        self.assertNotIn("KEYCLOAK_ADMIN_PASSWORD", gateway_environment)

        realm = json.loads((ROOT / "infrastructure/keycloak/hollow-parley-realm.json").read_text())
        self.assertEqual("hollow-parley", realm["realm"])
        self.assertNotIn("users", realm)
        clients = {client["clientId"]: client for client in realm["clients"]}
        browser = clients["hollow-parley-web"]
        self.assertTrue(browser["publicClient"])
        self.assertEqual("S256", browser["attributes"]["pkce.code.challenge.method"])
        self.assertFalse(browser["directAccessGrantsEnabled"])
        self.assertFalse(browser["serviceAccountsEnabled"])
        self.assertNotIn("secret", browser)
        audience_mapper = browser["protocolMappers"][0]
        self.assertEqual("oidc-audience-mapper", audience_mapper["protocolMapper"])
        self.assertEqual("hollow-parley-gateway", audience_mapper["config"]["included.client.audience"])
        self.assertFalse(clients["hollow-parley-gateway"]["standardFlowEnabled"])

    def test_gateway_routes_to_tls_upstreams_with_their_trusted_certificates(self):
        gateway = self.services["gateway"]
        gateway_environment = gateway["environment"]
        self.assertEqual("https://player-service:8443", gateway_environment["PLAYER_SERVICE_URI"])
        self.assertEqual("https://collection-service:8443", gateway_environment["COLLECTION_SERVICE_URI"])
        mounts = {mount["target"]: mount for mount in gateway["volumes"]}
        for index, name in enumerate(("player", "collection")):
            target = f"/run/tls/{name}.pem"
            self.assertEqual(
                target,
                gateway_environment[
                    f"SPRING_CLOUD_GATEWAY_SERVER_WEBFLUX_HTTPCLIENT_SSL_TRUSTED_X509_CERTIFICATES_{index}"
                ],
            )
            self.assertIn(target, mounts)
            self.assertTrue(mounts[target]["read_only"])
            self.assertEqual(
                {"backend", f"{name}-data"},
                set(self.services[f"{name}-service"]["networks"]),
            )

    def test_databases_and_migrators_have_disjoint_internal_networks_and_volumes(self):
        self.assertTrue(self.config["networks"]["backend"]["internal"])
        for name in ("player", "collection"):
            with self.subTest(service=name):
                network = f"{name}-data"
                self.assertTrue(self.config["networks"][network]["internal"])
                self.assertEqual({network}, set(self.services[f"{name}-postgres"]["networks"]))
                self.assertEqual({network}, set(self.services[f"{name}-migrator"]["networks"]))
                self.assertEqual({network, "backend"}, set(self.services[f"{name}-service"]["networks"]))
                volumes = self.services[f"{name}-postgres"]["volumes"]
                self.assertEqual(f"{name}-postgres-data", next(v["source"] for v in volumes if v["type"] == "volume"))
                self.assertTrue(next(v["read_only"] for v in volumes if v["type"] == "bind"))

    def test_migration_order_and_runtime_credentials(self):
        for name in ("player", "collection"):
            with self.subTest(service=name):
                db = f"{name}-postgres"
                migrator = f"{name}-migrator"
                app = self.services[f"{name}-service"]
                job = self.services[migrator]
                prefix = name.upper()
                self.assertEqual("service_healthy", job["depends_on"][db]["condition"])
                self.assertEqual("service_completed_successfully", app["depends_on"][migrator]["condition"])
                self.assertEqual("no", job["restart"])
                self.assertEqual("unless-stopped", app["restart"])
                self.assertEqual("unless-stopped", self.services[db]["restart"])
                self.assertEqual(job["image"], app["image"])
                self.assertEqual(job["build"]["context"], app["build"]["context"])
                self.assertIn(f"{prefix}_DB_MIGRATION_PASSWORD", job["environment"])
                self.assertIn(f"{prefix}_DB_RUNTIME_PASSWORD", app["environment"])
                self.assertNotIn(f"{prefix}_DB_MIGRATION_PASSWORD", app["environment"])
                self.assertNotIn(f"{prefix}_DB_RUNTIME_PASSWORD", job["environment"])
                self.assertNotIn(f"{prefix}_DB_ADMIN_PASSWORD", app["environment"])
                self.assertNotIn(f"{prefix}_DB_ADMIN_PASSWORD", job["environment"])
                for process in (app, job):
                    self.assertEqual("10001:10001", process["user"])
                    self.assertTrue(process["read_only"])
                    self.assertEqual(["ALL"], process["cap_drop"])
                    self.assertIn("no-new-privileges:true", process["security_opt"])

    def test_tls_mounts_are_read_only_and_server_keys_stay_with_their_owner(self):
        expected = {
            "player": {"/run/tls/server.pem", "/run/tls/server.key", "/run/tls/collection.pem",
                       "/run/tls/truststore.p12"},
            "collection": {"/run/tls/server.pem", "/run/tls/server.key", "/run/tls/truststore.p12"},
        }
        for name, paths in expected.items():
            app = self.services[f"{name}-service"]
            self.assertEqual(paths, {mount["target"] for mount in app["volumes"]})
            for mount in app["volumes"]:
                self.assertTrue(mount["read_only"])
                self.assertFalse(mount.get("bind", {}).get("create_host_path", False))
            probe = app["healthcheck"]["test"][1]
            self.assertIn(f"-verify_hostname {name}-service", probe)
            self.assertIn("-verify_return_error", probe)
        player = self.services["player-service"]["environment"]
        self.assertEqual("true", player["SERVER_SSL_ENABLED"])
        self.assertNotIn("PLAYER_ONBOARDING_COLLECTION_ORIGIN", player)
        self.assertNotIn("PLAYER_REWARDS_COLLECTIONORIGIN", player)
        collection = self.services["collection-service"]["environment"]
        self.assertTrue(collection["COLLECTION_OIDC_JWK_SET_URI"].startswith("https://"))

    def test_collection_passes_jwks_and_player_pins_while_starter_stays_disabled(self):
        environment = os.environ.copy()
        environment.update(
            COLLECTION_JWKS_TLS_CERTIFICATE_SHA256="a" * 64,
            COLLECTION_PLAYER_TLS_CERTIFICATE_SHA256="b" * 64,
            COLLECTION_STARTER_ENABLED="true",
        )
        result = subprocess.run(
            [*COMPOSE, "--env-file", ".env.backend.example", "config", "--format", "json"],
            cwd=ROOT, env=environment, check=True, capture_output=True, text=True,
        )
        services = json.loads(result.stdout)["services"]
        collection = services["collection-service"]["environment"]
        self.assertEqual("a" * 64, collection["COLLECTION_JWKS_TLS_CERTIFICATE_SHA256"])
        self.assertEqual("b" * 64, collection["COLLECTION_PLAYER_TLS_CERTIFICATE_SHA256"])
        self.assertEqual("false", collection["COLLECTION_STARTER_ENABLED"])

    def test_missing_tls_path_or_runtime_credential_fails_compose_resolution(self):
        example = (ROOT / ".env.backend.example").read_text().splitlines()
        with tempfile.TemporaryDirectory() as directory:
            env_file = Path(directory) / "backend.env"
            for missing in ("COLLECTION_TLS_PRIVATE_KEY_FILE", "COLLECTION_DB_RUNTIME_PASSWORD",
                            "COLLECTION_JWKS_TLS_CERTIFICATE_SHA256"):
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

    def test_starter_overlay_mounts_only_player_credential_directory(self):
        command = [*COMPOSE, "--env-file", ".env.backend.example", "-f", "compose.starter.yaml"]
        environment = os.environ.copy()
        environment["PLAYER_STARTER_TOKEN_DIRECTORY"] = "/test/rotating-player-secret"
        environment["PLAYER_ONBOARDING_COLLECTION_SUBJECT"] = "test-collection-account"
        result = subprocess.run([*command, "config", "--format", "json"],
                                cwd=ROOT, env=environment, check=True, capture_output=True, text=True)
        services = json.loads(result.stdout)["services"]
        player = services["player-service"]
        self.assertEqual("https://collection-service:8443", player["environment"]["PLAYER_ONBOARDING_COLLECTION_ORIGIN"])
        self.assertEqual("/run/tls/collection.pem", player["environment"]["PLAYER_ONBOARDING_COLLECTION_CERTIFICATE"])
        self.assertEqual("/run/player-starter-auth/token", player["environment"]["PLAYER_ONBOARDING_COLLECTION_TOKEN_FILE"])
        self.assertEqual("test-collection-account", player["environment"]["PLAYER_ONBOARDING_COLLECTION_SUBJECT"])
        mount = next(mount for mount in player["volumes"] if mount["target"] == "/run/player-starter-auth")
        self.assertEqual("/test/rotating-player-secret", mount["source"])
        self.assertTrue(mount["read_only"])
        self.assertFalse(mount.get("bind", {}).get("create_host_path", False))
        for name in set(services) - {"player-service"}:
            self.assertEqual(self.services[name], services[name])

        for missing in ("PLAYER_STARTER_TOKEN_DIRECTORY", "PLAYER_ONBOARDING_COLLECTION_SUBJECT"):
            with self.subTest(variable=missing):
                missing_input = environment.copy()
                del missing_input[missing]
                result = subprocess.run([*command, "config", "--quiet"], cwd=ROOT, env=missing_input,
                                        capture_output=True, text=True)
                self.assertNotEqual(0, result.returncode)
                self.assertIn(missing, result.stderr)


if __name__ == "__main__":
    unittest.main()
