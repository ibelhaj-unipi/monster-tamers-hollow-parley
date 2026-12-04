"""Generate short-lived service credentials for the disposable browser demo."""
import argparse
import base64
import json
import os
from pathlib import Path
import secrets
import ssl
import subprocess
import urllib.parse
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
DEMO = ROOT / ".local-demo"
REALM = "hollow-parley"
ISSUER = "https://localhost:8444/auth/realms/hollow-parley"
ACCOUNTS = {
    "player-service": ("collection:starter-grant:write", ["collection-service", "collection-service-internal"]),
    "collection-service": ("player:onboarding:read", ["player-service", "player-service-internal"]),
}


def run(args, data=None):
    result = subprocess.run(args, input=data, text=True, capture_output=True, check=False)
    if result.returncode:
        raise RuntimeError("The local Keycloak command failed. Check the running demo and admin configuration.")
    return result.stdout.strip()


def configure(compose):
    container = [*compose, "exec", "-T", "keycloak"]
    kcadm = "/opt/keycloak/bin/kcadm.sh"
    cfg = "/tmp/starter-admin-" + secrets.token_hex(8)

    def invoke(verb, endpoint, *args, data=None):
        return run([*container, kcadm, verb, endpoint, "-r", REALM, "--config", cfg, *args],
                   json.dumps(data) if data is not None else None)

    def get(endpoint, *args):
        return json.loads(invoke("get", endpoint, *args))

    def create(endpoint, data):
        return invoke("create", endpoint, "-i", "-f", "-", data=data)

    def account(name, scope, audiences):
        found = get("clients", "-q", f"clientId={name}")
        if found:
            client_id = found[0]["id"]
        else:
            existing_scope = next((item["id"] for item in get("client-scopes") if item["name"] == scope), None)
            scope_id = existing_scope or create("client-scopes", {
                "name": scope, "protocol": "openid-connect",
                "attributes": {"include.in.token.scope": "true", "display.on.consent.screen": "false"},
            })
            client_id = create("clients", {
                "clientId": name, "protocol": "openid-connect", "enabled": True,
                "publicClient": False, "serviceAccountsEnabled": True, "standardFlowEnabled": False,
                "directAccessGrantsEnabled": False, "secret": secrets.token_hex(32),
                "attributes": {"access.token.lifespan": "900"},
                "protocolMappers": [{
                    "name": f"Audience {audience}", "protocol": "openid-connect",
                    "protocolMapper": "oidc-audience-mapper",
                    "config": {"included.custom.audience": audience, "access.token.claim": "true"},
                } for audience in audiences],
            })
            for kind in ("default", "optional"):
                for old in get(f"clients/{client_id}/{kind}-client-scopes"):
                    invoke("delete", f"clients/{client_id}/{kind}-client-scopes/{old['id']}")
            invoke("update", f"clients/{client_id}/default-client-scopes/{scope_id}")
        subject = get(f"clients/{client_id}/service-account-user")["id"]
        secret = get(f"clients/{client_id}/client-secret")["value"]
        return subject, secret

    try:
        run([*container, "sh", "-ec",
             '/opt/keycloak/bin/kcadm.sh config credentials --server http://localhost:8080/auth '
             '--realm master --user "$KC_BOOTSTRAP_ADMIN_USERNAME" '
             '--password "$KC_BOOTSTRAP_ADMIN_PASSWORD" --config "$1"', "sh", cfg])
        return {name: account(name, *policy) for name, policy in ACCOUNTS.items()}
    finally:
        subprocess.run([*container, "rm", "-f", cfg], capture_output=True, check=False)


def token_for(name, subject, secret):
    scope, audiences = ACCOUNTS[name]
    request = urllib.request.Request(
        ISSUER + "/protocol/openid-connect/token",
        data=urllib.parse.urlencode({"grant_type": "client_credentials", "scope": scope}).encode(),
        headers={"Authorization": "Basic " + base64.b64encode(f"{name}:{secret}".encode()).decode(),
                 "Content-Type": "application/x-www-form-urlencoded"},
    )
    context = ssl.create_default_context(cafile=str(DEMO / "tls" / "gateway.pem"))
    with urllib.request.urlopen(request, context=context, timeout=15) as response:
        token = json.load(response)["access_token"]
    # The HTTPS issuer supplied the token; the services still verify its signature.
    body = token.split(".")[1]
    claims = json.loads(base64.urlsafe_b64decode(body + "=" * (-len(body) % 4)))
    audience = claims.get("aud", [])
    if isinstance(audience, str):
        audience = [audience]
    if (claims.get("iss"), claims.get("azp"), claims.get("sub"), claims.get("scope"), set(audience)) != (
        ISSUER, name, subject, scope, set(audiences)
    ):
        raise RuntimeError(f"The local issuer returned unexpected claims for {name}.")
    return token


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--project", default="hollow-parley-demo")
    parser.add_argument("--env-file", action="append", type=Path)
    args = parser.parse_args()
    env_files = args.env_file or [DEMO / "demo.env", DEMO / "demo.backend.env"]
    compose = ["docker", "compose", "-p", args.project]
    for path in env_files:
        compose.extend(["--env-file", str(path.resolve())])
    compose.extend(["-f", str(ROOT / "compose.yaml"), "-f", str(ROOT / "compose.backend.yaml")])
    accounts = configure(compose)
    tokens = {name: token_for(name, *account) for name, account in accounts.items()}

    os.umask(0o077)
    directory = DEMO / "starter-token"
    directory.mkdir(exist_ok=True)
    directory.chmod(0o755)
    pending = directory / (".next-" + secrets.token_hex(8))
    pending.write_text(tokens["player-service"], encoding="ascii")
    pending.chmod(0o444)  # UID 10001 reads this one file through a private, read-only bind.
    pending.replace(directory / "token")
    env = DEMO / "starter.env"
    env.write_text(
        f'PLAYER_STARTER_TOKEN_DIRECTORY="{directory.as_posix()}"\n'
        f'PLAYER_ONBOARDING_COLLECTION_SUBJECT={accounts["collection-service"][0]}\n'
        f'DEMO_PLAYER_CALLER_SUB={accounts["player-service"][0]}\n'
        f'DEMO_COLLECTION_CLIENT_SECRET={accounts["collection-service"][1]}\n',
        encoding="utf-8",
    )
    env.chmod(0o600)
    print("Both local service tokens match the required claims. Player token file refreshed.")


if __name__ == "__main__":
    try:
        main()
    except (OSError, RuntimeError, ValueError, KeyError) as error:
        raise SystemExit(f"Could not configure local starters: {error}") from None
