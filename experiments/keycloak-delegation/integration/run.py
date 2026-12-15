import argparse
import sys
import os
import pathlib
import tempfile
import subprocess
import json
import ssl
import urllib.request
import urllib.parse
import time
import secrets
import socket
import hashlib
import shutil

parser = argparse.ArgumentParser(
    description="Disposable real-Keycloak delegation acceptance; no production installation"
)
parser.add_argument("--application-checkout", required=True, type=pathlib.Path)
parser.add_argument("--keycloak-home", required=True, type=pathlib.Path)
parser.add_argument("--provider-jar", required=True, type=pathlib.Path)
parser.add_argument("--report-directory", required=True, type=pathlib.Path)
options = parser.parse_args()
report = options.report_directory.resolve()
report.mkdir(parents=True, exist_ok=True)
report.chmod(0o700)
(report / "delegation-provider-proof.json").unlink(missing_ok=True)
ROOT = options.application_checkout.resolve()
JAVA = str(pathlib.Path(os.environ["JAVA_HOME"]) / "bin/java")
if not (
    options.keycloak_home / "lib/lib/main/org.keycloak.keycloak-core-26.3.3.jar"
).is_file():
    raise SystemExit("Use a pristine Keycloak 26.3.3 distribution")
for artifact in [
    ROOT / "gateway/target/gateway-0.0.1-SNAPSHOT.jar",
    options.provider_jar,
    *[
        ROOT / f"services/{name}-service/target/{name}-service-0.0.1-SNAPSHOT.jar"
        for name in ["player", "collection", "encounter"]
    ],
]:
    if not artifact.is_file():
        raise SystemExit(
            "Build every artifact from the documented checkout before running"
        )
STATE = pathlib.Path(tempfile.mkdtemp(prefix="delegation-proof-"))
STATE.chmod(0o700)
children = []
db = "monster-browser-" + secrets.token_hex(4)
GATEWAY = "https://localhost:8444"
ISSUER = GATEWAY + "/auth/realms/hollow-parley"


def run(args, **kw):
    return subprocess.check_output(args, stderr=subprocess.STDOUT, **kw)


def launch(args, name, env=None, cwd=ROOT):
    f = open(STATE / (name + ".log"), "wb")
    p = subprocess.Popen(
        args,
        cwd=cwd,
        env={
            **{
                k: v
                for k, v in os.environ.items()
                if k in ["PATH", "LANG", "LC_ALL", "TZ", "TMPDIR"]
            },
            "NPM_CONFIG_CACHE": str(STATE / "npm-cache"),
            **(env or {}),
        },
        stdout=f,
        stderr=subprocess.STDOUT,
    )
    children.append(p)
    return p


def wait_url(url, ctx=None):
    for _ in range(150):
        try:
            with urllib.request.urlopen(url, context=ctx, timeout=2) as r:
                if r.status == 200:
                    return
        except Exception:
            if any(p.poll() is not None for p in children):
                raise RuntimeError("Fixture process exited before readiness")
            time.sleep(1)
    raise RuntimeError("Listener did not become ready: " + url)


def http(url, method="GET", data=None, token=None, ctx=None, form=False):
    headers = {}
    if token:
        headers["Authorization"] = "Bearer " + token
    if data is not None:
        data = (
            urllib.parse.urlencode(data).encode() if form else json.dumps(data).encode()
        )
        headers["Content-Type"] = (
            "application/x-www-form-urlencoded" if form else "application/json"
        )
    req = urllib.request.Request(url, data=data, method=method, headers=headers)
    with urllib.request.urlopen(req, context=ctx, timeout=20) as r:
        b = r.read()
        return json.loads(b) if b else None


try:
    for port in [8099, 8990, 8444, 9440, 9441, 9442, 9443]:
        with socket.socket() as s:
            s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
            s.bind(("127.0.0.1", port))
    for name in ["gateway", "player", "collection", "encounter", "keycloak"]:
        run(
            [
                "openssl",
                "req",
                "-x509",
                "-newkey",
                "rsa:2048",
                "-nodes",
                "-sha256",
                "-days",
                "1",
                "-subj",
                "/CN=localhost",
                "-addext",
                "subjectAltName=DNS:localhost,IP:127.0.0.1",
                "-addext",
                "basicConstraints=critical,CA:FALSE",
                "-keyout",
                str(STATE / (name + ".key")),
                "-out",
                str(STATE / (name + ".pem")),
            ]
        )
        (STATE / (name + ".key")).chmod(0o600)
        run(
            [
                str(pathlib.Path(JAVA).with_name("keytool")),
                "-importcert",
                "-noprompt",
                "-alias",
                name,
                "-storetype",
                "PKCS12",
                "-keystore",
                str(STATE / "trust.p12"),
                "-storepass",
                "fixture-trust",
                "-file",
                str(STATE / (name + ".pem")),
            ]
        )

    def pin(name):
        return hashlib.sha256(
            ssl.PEM_cert_to_DER_cert((STATE / (name + ".pem")).read_text())
        ).hexdigest()

    run(
        [
            "openssl",
            "req",
            "-x509",
            "-newkey",
            "rsa:2048",
            "-nodes",
            "-sha256",
            "-days",
            "1",
            "-subj",
            "/CN=Monster Tamers isolated rehearsal CA",
            "-addext",
            "basicConstraints=critical,CA:TRUE",
            "-addext",
            "keyUsage=critical,keyCertSign,cRLSign",
            "-keyout",
            str(STATE / "gateway-ca.key"),
            "-out",
            str(STATE / "gateway-ca.pem"),
        ]
    )
    (STATE / "gateway-ca.key").chmod(0o600)
    run(
        [
            "openssl",
            "req",
            "-new",
            "-key",
            str(STATE / "gateway.key"),
            "-subj",
            "/CN=localhost",
            "-out",
            str(STATE / "gateway.csr"),
        ]
    )
    (STATE / "gateway.ext").write_text(
        "subjectAltName=DNS:localhost,IP:127.0.0.1\nbasicConstraints=critical,CA:FALSE\nkeyUsage=critical,digitalSignature,keyEncipherment\nextendedKeyUsage=serverAuth\n"
    )
    run(
        [
            "openssl",
            "x509",
            "-req",
            "-in",
            str(STATE / "gateway.csr"),
            "-CA",
            str(STATE / "gateway-ca.pem"),
            "-CAkey",
            str(STATE / "gateway-ca.key"),
            "-CAcreateserial",
            "-days",
            "1",
            "-sha256",
            "-extfile",
            str(STATE / "gateway.ext"),
            "-out",
            str(STATE / "gateway.pem"),
        ]
    )
    run(
        [
            str(pathlib.Path(JAVA).with_name("keytool")),
            "-delete",
            "-alias",
            "gateway",
            "-keystore",
            str(STATE / "trust.p12"),
            "-storepass",
            "fixture-trust",
        ]
    )
    for alias in ["gateway", "gateway-ca"]:
        run(
            [
                str(pathlib.Path(JAVA).with_name("keytool")),
                "-importcert",
                "-noprompt",
                "-alias",
                alias,
                "-storetype",
                "PKCS12",
                "-keystore",
                str(STATE / "trust.p12"),
                "-storepass",
                "fixture-trust",
                "-file",
                str(STATE / (alias + ".pem")),
            ]
        )
    run(["openssl", "genrsa", "-out", str(STATE / "frontend.key"), "2048"])
    (STATE / "frontend.key").chmod(0o600)
    run(
        [
            "openssl",
            "req",
            "-new",
            "-key",
            str(STATE / "frontend.key"),
            "-subj",
            "/CN=localhost",
            "-out",
            str(STATE / "frontend.csr"),
        ]
    )
    run(
        [
            "openssl",
            "x509",
            "-req",
            "-in",
            str(STATE / "frontend.csr"),
            "-CA",
            str(STATE / "gateway-ca.pem"),
            "-CAkey",
            str(STATE / "gateway-ca.key"),
            "-CAcreateserial",
            "-days",
            "1",
            "-sha256",
            "-extfile",
            str(STATE / "gateway.ext"),
            "-out",
            str(STATE / "frontend.pem"),
        ]
    )
    ctx = ssl.create_default_context(cafile=str(STATE / "gateway-ca.pem"))
    admin = secrets.token_urlsafe(24)
    (STATE / "admin.secret").write_text(admin)
    (STATE / "admin.secret").chmod(0o600)
    pw = secrets.token_urlsafe(24)
    (STATE / "pg.env").write_text("POSTGRES_PASSWORD=" + pw + "\n")
    (STATE / "pg.env").chmod(0o600)
    run(
        [
            "docker",
            "run",
            "-d",
            "--name",
            db,
            "--env-file",
            str(STATE / "pg.env"),
            "-p",
            "127.0.0.1::5432",
            "postgres:16.10-alpine3.22@sha256:029660641a0cfc575b14f336ba448fb8a75fd595d42e1fa316b9fb4378742297",
        ]
    )
    for _ in range(60):
        if (
            subprocess.run(
                [
                    "docker",
                    "exec",
                    db,
                    "pg_isready",
                    "-h",
                    "127.0.0.1",
                    "-U",
                    "postgres",
                ],
                capture_output=True,
            ).returncode
            == 0
        ):
            break
        time.sleep(1)
    port = json.loads(run(["docker", "inspect", db]))[0]["NetworkSettings"]["Ports"][
        "5432/tcp"
    ][0]["HostPort"]
    creds = {}
    for name in ["player", "collection", "encounter", "keycloak"]:
        mp, rp = secrets.token_urlsafe(24), secrets.token_urlsafe(24)
        creds[name] = (mp, rp)
        sql = f"""CREATE ROLE {name}_migrator LOGIN PASSWORD '{mp}';
CREATE ROLE {name}_runtime LOGIN PASSWORD '{rp}';
CREATE DATABASE {name}_rehearsal OWNER {name}_migrator;
REVOKE ALL ON DATABASE {name}_rehearsal FROM PUBLIC;
GRANT CONNECT ON DATABASE {name}_rehearsal TO {name}_migrator, {name}_runtime;
"""
        run(
            [
                "docker",
                "exec",
                "-i",
                db,
                "psql",
                "-U",
                "postgres",
                "-v",
                "ON_ERROR_STOP=1",
            ],
            input=sql.encode(),
        )
        sql = "REVOKE CREATE ON SCHEMA public FROM PUBLIC;"
        run(
            [
                "docker",
                "exec",
                "-i",
                db,
                "psql",
                "-U",
                "postgres",
                "-d",
                name + "_rehearsal",
                "-v",
                "ON_ERROR_STOP=1",
            ],
            input=sql.encode(),
        )
    kc = STATE / "keycloak"
    shutil.copytree(
        options.keycloak_home, kc, ignore=shutil.ignore_patterns("data", "providers")
    )
    (kc / "providers").mkdir()
    shutil.copyfile(options.provider_jar, kc / "providers/delegation.jar")
    imports = kc / "data/import"
    imports.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(
        ROOT / "infrastructure/keycloak/hollow-parley-realm.json",
        imports / "hollow-parley-realm.json",
    )
    identity_ctx = ssl.create_default_context(cafile=str(STATE / "keycloak.pem"))
    kc_args = [
        str(kc / "bin/kc.sh"),
        "start",
        "--import-realm",
        "--db=postgres",
        "--cache=local",
        "--http-enabled=true",
        "--http-host=127.0.0.1",
        "--http-port=8099",
        "--http-management-port=8990",
        "--http-relative-path=/auth",
        "--hostname=" + GATEWAY + "/auth",
        "--https-port=9440",
        "--https-certificate-file=" + str(STATE / "keycloak.pem"),
        "--https-certificate-key-file=" + str(STATE / "keycloak.key"),
    ]
    kc_env = {
        "JAVA_HOME": str(pathlib.Path(JAVA).parents[1]),
        "KC_BOOTSTRAP_ADMIN_USERNAME": "rehearsal-admin",
        "KC_BOOTSTRAP_ADMIN_PASSWORD": admin,
        "KC_DB_URL": f"jdbc:postgresql://127.0.0.1:{port}/keycloak_rehearsal",
        "KC_DB_USERNAME": "keycloak_migrator",
        "KC_DB_PASSWORD": creds["keycloak"][0],
        "MT_DELEGATION_ENABLED": "true",
        "MT_DELEGATION_ISSUER": ISSUER,
        "MT_DELEGATION_CLIENT_ID": "encounter-service",
        "MT_DELEGATION_PLAYER_ORIGIN": "https://127.0.0.1:9441",
        "MT_DELEGATION_PLAYER_CERTIFICATE": str(STATE / "player.pem"),
        "MT_DELEGATION_SECONDS": "300",
    }
    kc_process = launch(kc_args, "keycloak", kc_env)

    wait_url(
        "https://localhost:9440/auth/realms/hollow-parley/.well-known/openid-configuration",
        identity_ctx,
    )
    run(
        [
            "docker",
            "exec",
            "-i",
            db,
            "psql",
            "-U",
            "postgres",
            "-d",
            "keycloak_rehearsal",
            "-v",
            "ON_ERROR_STOP=1",
        ],
        input=b"GRANT USAGE ON SCHEMA public TO keycloak_runtime; GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO keycloak_runtime; GRANT USAGE, SELECT, UPDATE ON ALL SEQUENCES IN SCHEMA public TO keycloak_runtime;",
    )
    at = http(
        "https://localhost:9440/auth/realms/master/protocol/openid-connect/token",
        "POST",
        {
            "client_id": "admin-cli",
            "grant_type": "password",
            "username": "rehearsal-admin",
            "password": admin,
        },
        form=True,
        ctx=identity_ctx,
    )["access_token"]
    base = "https://localhost:9440/auth/admin/realms/hollow-parley/"

    def api(path, method="GET", data=None):
        return http(base + path, method, data, at, ctx=identity_ctx)

    web = api("clients?clientId=hollow-parley-web")[0]
    web = api("clients/" + web["id"])
    web["redirectUris"] = ["https://localhost:5174/*"]
    web["webOrigins"] = ["https://localhost:5174"]
    web["rootUrl"] = "https://localhost:5174"
    web["baseUrl"] = "https://localhost:5174"
    api("clients/" + web["id"], "PUT", web)
    accounts = {}
    for name, scope, aud in [
        (
            "player-service",
            "collection:starter-grant:write",
            ["collection-service", "collection-service-internal"],
        ),
        (
            "collection-service",
            "player:onboarding:read",
            ["player-service", "player-service-internal"],
        ),
    ]:
        secret = secrets.token_urlsafe(32)
        api(
            "client-scopes",
            "POST",
            {
                "name": scope,
                "protocol": "openid-connect",
                "attributes": {"include.in.token.scope": "true"},
            },
        )
        scopeid = next(v["id"] for v in api("client-scopes") if v["name"] == scope)
        api(
            "clients",
            "POST",
            {
                "clientId": name,
                "enabled": True,
                "publicClient": False,
                "serviceAccountsEnabled": True,
                "standardFlowEnabled": False,
                "directAccessGrantsEnabled": False,
                "secret": secret,
                "protocolMappers": [
                    {
                        "name": a,
                        "protocol": "openid-connect",
                        "protocolMapper": "oidc-audience-mapper",
                        "config": {
                            "included.custom.audience": a,
                            "access.token.claim": "true",
                        },
                    }
                    for a in aud
                ],
            },
        )
        client = next(v["id"] for v in api("clients") if v["clientId"] == name)
        for kind in ["default", "optional"]:
            for old in api(f"clients/{client}/{kind}-client-scopes"):
                api(f"clients/{client}/{kind}-client-scopes/" + old["id"], "DELETE")
        api(f"clients/{client}/default-client-scopes/{scopeid}", "PUT")
        accounts[name] = {
            "sub": api(f"clients/{client}/service-account-user")["id"],
            "secret": secret,
            "scope": scope,
        }
    encounter_secret = secrets.token_urlsafe(32)
    api(
        "clients",
        "POST",
        {
            "clientId": "encounter-service",
            "enabled": True,
            "publicClient": False,
            "serviceAccountsEnabled": True,
            "standardFlowEnabled": False,
            "directAccessGrantsEnabled": False,
            "secret": encounter_secret,
            "protocol": "openid-connect",
        },
    )
    enc_client = api("clients?clientId=encounter-service")[0]["id"]
    enc_subject = api("clients/" + enc_client + "/service-account-user")["id"]
    (STATE / "encounter-client.json").write_text(
        json.dumps(
            {
                "clientId": "encounter-service",
                "secret": encounter_secret,
                "subject": enc_subject,
            }
        )
    )
    (STATE / "encounter-client.json").chmod(0o600)
    users = []
    for suffix in ["a", "b"]:
        user = {
            "username": "browser-" + suffix + "-" + secrets.token_hex(4),
            "password": "A9!" + secrets.token_urlsafe(20),
        }
        api(
            "users",
            "POST",
            {
                "username": user["username"],
                "email": user["username"] + "@example.test",
                "firstName": "Browser",
                "lastName": suffix,
                "enabled": True,
                "emailVerified": True,
                "requiredActions": [],
                "credentials": [
                    {"type": "password", "value": user["password"], "temporary": False}
                ],
            },
        )
        users.append(user)
    (STATE / "users.json").write_text(json.dumps(users))
    (STATE / "users.json").chmod(0o600)
    kc_process.terminate()
    kc_process.wait(timeout=30)
    children.remove(kc_process)
    kc_env.update(
        {"KC_DB_USERNAME": "keycloak_runtime", "KC_DB_PASSWORD": creds["keycloak"][1]}
    )
    kc_env.pop("KC_BOOTSTRAP_ADMIN_PASSWORD", None)
    kc_env.pop("KC_BOOTSTRAP_ADMIN_USERNAME", None)
    kc_process = launch(kc_args, "keycloak-runtime", kc_env)
    wait_url(
        "https://localhost:9440/auth/realms/hollow-parley/.well-known/openid-configuration",
        identity_ctx,
    )
    denial = subprocess.run(
        [
            "docker",
            "exec",
            "-i",
            db,
            "psql",
            "-U",
            "postgres",
            "-d",
            "keycloak_rehearsal",
            "-v",
            "ON_ERROR_STOP=1",
        ],
        input=b"SET ROLE keycloak_runtime; CREATE TABLE public.unexpected_delegation_table(id integer);",
        capture_output=True,
    )
    if denial.returncode == 0 or b"permission denied" not in denial.stderr:
        raise RuntimeError("Identity runtime DDL restriction was not verified")

    def common(name, serverport):
        prefix = name.upper()
        mp, rp = creds[name]
        return {
            prefix + "_DB_URL": f"jdbc:postgresql://127.0.0.1:{port}/{name}_rehearsal",
            prefix + "_DB_RUNTIME_USER": name + "_runtime",
            prefix + "_DB_RUNTIME_PASSWORD": rp,
            "SERVER_ADDRESS": "127.0.0.1",
            "SERVER_PORT": str(serverport),
            "SERVER_SSL_ENABLED": "true",
            "SERVER_SSL_CERTIFICATE": str(STATE / (name + ".pem")),
            "SERVER_SSL_CERTIFICATE_PRIVATE_KEY": str(STATE / (name + ".key")),
            prefix + "_OIDC_ISSUER": ISSUER,
            prefix + "_OIDC_JWK_SET_URI": ISSUER + "/protocol/openid-connect/certs",
            prefix + "_OIDC_AUDIENCE": name + "-service",
        }

    jars = {
        name: ROOT / f"services/{name}-service/target/{name}-service-0.0.1-SNAPSHOT.jar"
        for name in ["player", "collection"]
    }
    jars["encounter"] = (
        ROOT / "services/encounter-service/target/encounter-service-0.0.1-SNAPSHOT.jar"
    )
    artifact_dir = STATE / "artifacts"
    artifact_dir.mkdir()
    for service, source in list(jars.items()):
        destination = artifact_dir / (service + ".jar")
        shutil.copyfile(source, destination)
        jars[service] = destination
    gateway_jar = artifact_dir / "gateway.jar"
    shutil.copyfile(ROOT / "gateway/target/gateway-0.0.1-SNAPSHOT.jar", gateway_jar)
    shutil.copyfile(
        ROOT / "tests/integration/browser-protocol/rehearse.py", STATE / "protocol.py"
    )
    trust = [
        "-Djavax.net.ssl.trustStore=" + str(STATE / "trust.p12"),
        "-Djavax.net.ssl.trustStorePassword=fixture-trust",
        "-Djavax.net.ssl.trustStoreType=PKCS12",
    ]
    for name in jars:
        env = common(
            name, {"player": 9441, "collection": 9442, "encounter": 9443}[name]
        )
        env.update(
            {
                name.upper() + "_DB_MIGRATION_USER": name + "_migrator",
                name.upper() + "_DB_MIGRATION_PASSWORD": creds[name][0],
            }
        )
        args = [
            JAVA,
            *trust,
            "-Dloader.main=it.unipi.monstertamers."
            + name
            + "service."
            + name.capitalize()
            + "MigrationCommand",
            "-cp",
            str(jars[name]),
            "org.springframework.boot.loader.launch.PropertiesLauncher",
        ]
        with open(STATE / (name + "-migration.log"), "wb") as log:
            subprocess.run(
                args,
                cwd=ROOT,
                env={
                    **{
                        k: v
                        for k, v in os.environ.items()
                        if k in ["PATH", "LANG", "LC_ALL", "TZ", "TMPDIR"]
                    },
                    **env,
                },
                stdout=log,
                stderr=subprocess.STDOUT,
                check=True,
            )
    tokenfile = STATE / "starter.token"
    tokenfile.write_text("pending")
    tokenfile.chmod(0o600)
    player = common("player", 9441)
    player["SPRING_APPLICATION_JSON"] = json.dumps(
        {
            "player": {
                "onboarding": {
                    "collection-origin": "https://127.0.0.1:9442",
                    "collection-token-file": str(tokenfile),
                    "collection-certificate": str(STATE / "collection.pem"),
                    "collection-subject": accounts["collection-service"]["sub"],
                    "collection-client-id": "collection-service",
                    "internal-audience": "player-service-internal",
                    "worker-enabled": True,
                }
            }
        }
    )
    collection = common("collection", 9442)
    collection.update(
        {
            "COLLECTION_TEAM_SNAPSHOT_CALLER_AZP": "encounter-service",
            "COLLECTION_TEAM_SNAPSHOT_CALLER_SUB": enc_subject,
            "COLLECTION_CAPTURE_CALLER_AZP": "encounter-service",
            "COLLECTION_CAPTURE_CALLER_SUB": enc_subject,
        }
    )
    collection.update(
        {
            "COLLECTION_TLS_CERTIFICATE": str(STATE / "collection.pem"),
            "COLLECTION_TLS_PRIVATE_KEY": str(STATE / "collection.key"),
            "COLLECTION_STARTER_ENABLED": "true",
            "COLLECTION_OIDC_INTERNAL_AUDIENCE": "collection-service-internal",
            "COLLECTION_STARTER_CALLER_AZP": "player-service",
            "COLLECTION_STARTER_CALLER_SUB": accounts["player-service"]["sub"],
            "COLLECTION_PLAYER_PROFILE_URI": "https://127.0.0.1:9441/api/v1/players/me/state",
            "COLLECTION_PLAYER_ONBOARDING_URI": "https://127.0.0.1:9441/internal/v1/players",
            "COLLECTION_PLAYER_TOKEN_URI": ISSUER + "/protocol/openid-connect/token",
            "COLLECTION_PLAYER_CLIENT_ID": "collection-service",
            "COLLECTION_PLAYER_CLIENT_SECRET": accounts["collection-service"]["secret"],
            "COLLECTION_PLAYER_TLS_CERTIFICATE_SHA256": pin("player"),
            "COLLECTION_IDENTITY_TLS_CERTIFICATE_SHA256": pin("gateway"),
            "COLLECTION_JWKS_TLS_CERTIFICATE_SHA256": pin("gateway"),
        }
    )
    player["PLAYER_REWARDS_RULES_VERSION"] = "v1.0"
    player["PLAYER_REWARDS_POLICY_DIGEST"] = (
        "4d70d8e1170ff9ea387e28a5bbaff52a437f39ff863455e2f641da72f22e6515"
    )
    player["PLAYER_REWARDS_INTERNAL_AUDIENCE"] = "player-service-internal"
    player["PLAYER_REWARDS_ENCOUNTER_CLIENT_ID"] = "encounter-service"
    player["PLAYER_REWARDS_ENCOUNTER_SUBJECT"] = enc_subject
    player_process = launch(
        [JAVA, *trust, "-jar", str(jars["player"])], "player", player
    )
    launch([JAVA, *trust, "-jar", str(jars["collection"])], "collection", collection)
    encounter = common("encounter", 9443)
    encounter.update(
        {
            "ENCOUNTER_PLAYER_ORIGIN": "https://127.0.0.1:9441",
            "ENCOUNTER_PLAYER_CERTIFICATE": str(STATE / "player.pem"),
            "ENCOUNTER_COLLECTION_ORIGIN": "https://127.0.0.1:9442",
            "ENCOUNTER_COLLECTION_CERTIFICATE": str(STATE / "collection.pem"),
            "ENCOUNTER_SETTLEMENT_WORKER_ENABLED": "false",
        }
    )
    launch([JAVA, *trust, "-jar", str(jars["encounter"])], "encounter", encounter)
    gateway = {
        "SERVER_ADDRESS": "127.0.0.1",
        "GATEWAY_PORT": "8444",
        "SERVER_SSL_ENABLED": "true",
        "SERVER_SSL_CERTIFICATE": str(STATE / "gateway.pem"),
        "SERVER_SSL_CERTIFICATE_PRIVATE_KEY": str(STATE / "gateway.key"),
        "GATEWAY_OIDC_ISSUER": ISSUER,
        "GATEWAY_OIDC_JWK_SET_URI": "https://127.0.0.1:9440/auth/realms/hollow-parley/protocol/openid-connect/certs",
        "GATEWAY_OIDC_AUDIENCE": "hollow-parley-gateway",
        "KEYCLOAK_SERVICE_URI": "https://127.0.0.1:9440",
        "SPRING_CLOUD_GATEWAY_SERVER_WEBFLUX_HTTPCLIENT_SSL_TRUSTED_X509_CERTIFICATES_3": str(
            STATE / "keycloak.pem"
        ),
        "PLAYER_SERVICE_URI": "https://127.0.0.1:9441",
        "COLLECTION_SERVICE_URI": "https://127.0.0.1:9442",
        "ENCOUNTER_SERVICE_URI": "https://127.0.0.1:9443",
        "SPRING_CLOUD_GATEWAY_SERVER_WEBFLUX_HTTPCLIENT_SSL_TRUSTED_X509_CERTIFICATES_2": str(
            STATE / "encounter.pem"
        ),
        "GATEWAY_CORS_ORIGINS": "https://localhost:5174",
        "SPRING_CLOUD_GATEWAY_SERVER_WEBFLUX_HTTPCLIENT_SSL_TRUSTED_X509_CERTIFICATES_0": str(
            STATE / "player.pem"
        ),
        "SPRING_CLOUD_GATEWAY_SERVER_WEBFLUX_HTTPCLIENT_SSL_TRUSTED_X509_CERTIFICATES_1": str(
            STATE / "collection.pem"
        ),
    }
    launch(
        [JAVA, *trust, "-jar", str(gateway_jar)],
        "gateway",
        gateway,
    )
    wait_url(ISSUER + "/protocol/openid-connect/certs", ctx)
    account = accounts["player-service"]
    token = http(
        ISSUER + "/protocol/openid-connect/token",
        "POST",
        {
            "grant_type": "client_credentials",
            "client_id": "player-service",
            "client_secret": account["secret"],
            "scope": account["scope"],
        },
        ctx=ctx,
        form=True,
    )["access_token"]
    tokenfile.write_text(token)
    for service, serviceport in [
        ("player", 9441),
        ("collection", 9442),
        ("encounter", 9443),
    ]:
        direct = ssl.create_default_context(cafile=str(STATE / (service + ".pem")))
        for attempt in range(90):
            try:
                urllib.request.urlopen(
                    "https://127.0.0.1:" + str(serviceport) + "/api/v1/sightings/me",
                    context=direct,
                    timeout=2,
                )
            except urllib.error.HTTPError as error:
                if error.code in [401, 403, 404]:
                    break
            except Exception:
                time.sleep(1)
        else:
            raise RuntimeError("Service not ready: " + service)
    (STATE / "ready").touch()
    print("Disposable services ready", flush=True)
    acceptance = subprocess.Popen(
        [
            sys.executable,
            str(pathlib.Path(__file__).with_name("verify.py")),
            "--state",
            str(STATE),
            "--application-checkout",
            str(ROOT),
            "--report-directory",
            str(report),
        ],
        cwd=ROOT,
        env={
            k: v
            for k, v in os.environ.items()
            if k in ["PATH", "JAVA_HOME", "LANG", "LC_ALL", "TZ", "TMPDIR"]
        },
    )
    for _ in range(3600):
        if acceptance.poll() is not None:
            if acceptance.returncode:
                raise RuntimeError(
                    "Acceptance failed; no success report should be used"
                )
            break
        for action in [
            "stop-player",
            "start-player",
            "restart-keycloak",
            "restart-keycloak-short",
        ]:
            command = STATE / action
            if not command.exists():
                continue
            if action == "stop-player":
                player_process.terminate()
                player_process.wait(timeout=20)
                children.remove(player_process)
            elif action == "start-player":
                player_process = launch(
                    [JAVA, *trust, "-jar", str(jars["player"])], "player", player
                )
            else:
                kc_process.terminate()
                kc_process.wait(timeout=30)
                children.remove(kc_process)
                kc_env.update(
                    {
                        "KC_DB_USERNAME": "keycloak_runtime",
                        "KC_DB_PASSWORD": creds["keycloak"][1],
                    }
                )
                if action == "restart-keycloak-short":
                    kc_env["MT_DELEGATION_SECONDS"] = "2"
                kc_process = launch(kc_args, "keycloak-restart", kc_env)
                wait_url(
                    "https://localhost:9440/auth/realms/hollow-parley/.well-known/openid-configuration",
                    identity_ctx,
                )
            command.unlink()
            (STATE / (action + ".done")).touch()
        if any(p.poll() is not None for p in children):
            raise RuntimeError("A rehearsal process exited")
        time.sleep(1)
    else:
        raise RuntimeError("Acceptance deadline exceeded")
    result_file = report / "delegation-provider-proof.json"
    if not result_file.exists():
        raise RuntimeError("Acceptance produced no report")
    result = json.loads(result_file.read_text())
    if result.get("result") != "PASS":
        raise RuntimeError("Acceptance did not pass")
    result["provenance"] = {
        "applicationCommit": subprocess.check_output(
            ["git", "rev-parse", "HEAD"], cwd=ROOT, text=True
        ).strip(),
        "providerSha256": hashlib.sha256(
            (kc / "providers/delegation.jar").read_bytes()
        ).hexdigest(),
        "applicationJars": {
            name: hashlib.sha256(path.read_bytes()).hexdigest()
            for name, path in {
                **jars,
                "gateway": gateway_jar,
            }.items()
        },
        "identityRuntimeDdlDenied": True,
    }
    result_file.write_text(json.dumps(result, indent=2) + "\n")

finally:
    if "acceptance" in globals() and acceptance.poll() is None:
        acceptance.terminate()
        acceptance.wait(timeout=10)
    for p in reversed(children):
        if p.poll() is None:
            p.terminate()
    for p in children:
        try:
            p.wait(timeout=10)
        except subprocess.TimeoutExpired:
            p.kill()
    subprocess.run(["docker", "rm", "-f", "-v", db], capture_output=True)
    shutil.rmtree(STATE)
    print("Disposable services stopped and credentials removed", flush=True)
