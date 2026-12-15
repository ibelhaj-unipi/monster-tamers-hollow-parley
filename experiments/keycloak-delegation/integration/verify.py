import argparse
import base64
import concurrent.futures
import importlib.util
import json
import ssl
import time
import urllib.request
import urllib.error
import urllib.parse
import uuid
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

parser = argparse.ArgumentParser()
parser.add_argument("--state", required=True, type=Path)
parser.add_argument("--application-checkout", required=True, type=Path)
parser.add_argument("--report-directory", required=True, type=Path)
options = parser.parse_args()
ROOT = options.application_checkout
STATE = options.state
spec = importlib.util.spec_from_file_location("rehearsal", STATE / "protocol.py")
m = importlib.util.module_from_spec(spec)
spec.loader.exec_module(m)
suite = m.Rehearsal(
    "https://localhost:8444",
    "https://localhost:5174/auth/callback",
    STATE / "gateway-ca.pem",
)
ctx = ssl.create_default_context(cafile=str(STATE / "keycloak.pem"))
basic = json.loads((STATE / "encounter-client.json").read_text())
base = "https://localhost:9440/auth/realms/hollow-parley/encounter-delegations"
checks = []


def note(s):
    checks.append(s)
    print(s, flush=True)


def call(
    path,
    method="GET",
    body=None,
    expected=200,
    credentials=basic,
    origin=base,
    headers=None,
):
    h = {"Accept": "application/json", "Content-Type": "application/json"}
    if credentials:
        h["Authorization"] = (
            "Basic "
            + base64.b64encode(
                (credentials["clientId"] + ":" + credentials["secret"]).encode()
            ).decode()
        )
    h.update(headers or {})
    req = urllib.request.Request(
        origin + path,
        data=json.dumps(body).encode() if body is not None else None,
        headers=h,
        method=method,
    )
    try:
        with urllib.request.urlopen(req, context=ctx, timeout=30) as r:
            status = r.status
            data = r.read()
    except urllib.error.HTTPError as error:
        status = error.code
        data = error.read()
    if status != expected:
        print("Unexpected provider status", status, "expected", expected, flush=True)
    m.require(status == expected, "Delegation status mismatch")
    return json.loads(data) if data else None


def claims(token):
    value = token.split(".")[1]
    return json.loads(base64.urlsafe_b64decode(value + "=" * (-len(value) % 4)))


def direct(service, port, path, method, token, body, expected, key=None):
    headers = {"Authorization": "Bearer " + token, "Content-Type": "application/json"}
    if key:
        headers["Idempotency-Key"] = key
    request = urllib.request.Request(
        "https://localhost:" + str(port) + path,
        data=json.dumps(body).encode() if body is not None else None,
        method=method,
        headers=headers,
    )
    try:
        with urllib.request.urlopen(
            request,
            context=ssl.create_default_context(cafile=str(STATE / (service + ".pem"))),
            timeout=20,
        ) as r:
            status = r.status
            data = r.read()
    except urllib.error.HTTPError as error:
        status = error.code
        data = error.read()
    if status != expected:
        print("Unexpected recipient status", status, "expected", expected, flush=True)
    m.require(status == expected, "Recipient status mismatch")
    return json.loads(data) if data else None


def command(name):
    done = STATE / (name + ".done")
    done.unlink(missing_ok=True)
    (STATE / name).touch()
    deadline = time.monotonic() + 120
    while not done.exists():
        m.require(time.monotonic() < deadline, "Fixture control timed out")
        time.sleep(1)
    done.unlink()


def admin(path, method="GET", body=None):
    req = urllib.request.Request(
        "https://localhost:9440/auth/admin/realms/hollow-parley/" + path,
        data=json.dumps(body).encode() if body is not None else None,
        method=method,
        headers={
            "Authorization": "Bearer " + admin_token,
            "Content-Type": "application/json",
        },
    )
    with urllib.request.urlopen(req, context=ctx, timeout=20) as r:
        value = r.read()
        return json.loads(value) if value else None


def admin_login():
    form = urllib.parse.urlencode(
        {
            "grant_type": "password",
            "client_id": "admin-cli",
            "username": "rehearsal-admin",
            "password": (STATE / "admin.secret").read_text(),
        }
    ).encode()
    with urllib.request.urlopen(
        urllib.request.Request(
            "https://localhost:9440/auth/realms/master/protocol/openid-connect/token",
            data=form,
        ),
        context=ctx,
        timeout=20,
    ) as r:
        return json.load(r)["access_token"]


try:
    users = json.loads((STATE / "users.json").read_text())
    tokens = [suite.login(u) for u in users]
    for token, charter in zip(tokens, ["MEDIATOR", "DROVER"]):
        suite.onboarding(token, charter)
    players = [suite.request("/api/v1/players/me/state", token=t) for t in tokens]
    before = [dict(p) for p in players]
    reservations = [str(uuid.uuid4()), str(uuid.uuid4())]
    body = lambda i: {"rulesVersion": "v1.0", "userToken": tokens[i]}
    grants = [
        call("/reservations/" + reservations[i], "PUT", body(i), 201) for i in range(2)
    ]
    m.require(
        [g["playerId"] for g in grants] == [p["playerId"] for p in players],
        "Issuer did not resolve canonical players",
    )
    note(
        "Real Keycloak provider created two canonical Player-bound grants through verified HTTPS"
    )
    for i in range(2):
        m.require(
            call("/reservations/" + reservations[i], "PUT", body(i)) == grants[i],
            "Replay changed grant metadata",
        )
    call("/reservations/" + reservations[0], "PUT", body(1), 409)
    with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
        replies = list(
            pool.map(
                lambda _: call("/reservations/" + reservations[0], "PUT", body(0)),
                range(4),
            )
        )
    m.require(all(r == grants[0] for r in replies), "Concurrent replay changed a grant")
    note(
        "Exact/concurrent reservation replay preserved immutable grant identity and expiry; swapped-player conflict rejected"
    )

    class LostAcknowledgement(BaseHTTPRequestHandler):
        committed = None

        def log_message(self, *_):
            pass

        def do_PUT(self):
            data = self.rfile.read(int(self.headers["Content-Length"]))
            request = urllib.request.Request(
                base + self.path,
                data=data,
                method="PUT",
                headers={
                    "Authorization": self.headers["Authorization"],
                    "Content-Type": "application/json",
                },
            )
            with urllib.request.urlopen(request, context=ctx, timeout=20) as upstream:
                m.require(
                    upstream.status == 201,
                    "Fault relay did not observe a committed grant",
                )
                LostAcknowledgement.committed = json.loads(upstream.read())
            response = b'{"error":"acknowledgement_lost"}'
            self.send_response(503)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(response)))
            self.end_headers()
            self.wfile.write(response)

    relay = ThreadingHTTPServer(("127.0.0.1", 0), LostAcknowledgement)
    relay_tls = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    relay_tls.load_cert_chain(STATE / "keycloak.pem", STATE / "keycloak.key")
    relay.socket = relay_tls.wrap_socket(relay.socket, server_side=True)
    thread = threading.Thread(target=relay.serve_forever, daemon=True)
    thread.start()
    lost_reservation = str(uuid.uuid4())
    try:
        call(
            "/reservations/" + lost_reservation,
            "PUT",
            body(0),
            503,
            origin="https://localhost:" + str(relay.server_port),
        )
    finally:
        relay.shutdown()
        relay.server_close()
        thread.join(timeout=5)
    recovered = call("/reservations/" + lost_reservation)
    m.require(
        recovered == LostAcknowledgement.committed,
        "Lost acknowledgement recovery changed the committed grant",
    )
    m.require(
        call("/reservations/" + lost_reservation, "PUT", body(0)) == recovered,
        "Lost acknowledgement retry duplicated a grant",
    )
    note(
        "A real issuer commit followed by a lost acknowledgement recovered the original immutable grant"
    )

    def mint(i, op):
        return call(
            "/grants/" + grants[i]["grantId"] + "/token", "POST", {"operation": op}
        )["access_token"]

    service_tokens = [mint(i, "player-snapshot") for i in range(2)]
    for i, t in enumerate(service_tokens):
        c = claims(t)
        m.require(
            c["sub"] == basic["subject"]
            and c["azp"] == "encounter-service"
            and c["player_id"] == players[i]["playerId"]
            and set(c["aud"]) == {"player-service", "player-service-internal"}
            and c["scope"] == "player:snapshot:write"
            and 0 < c["exp"] - c["iat"] <= 60,
            "Issued service claims incompatible",
        )
        snapshots = []
    for i, t in enumerate(service_tokens):
        request = {
            "encounterId": reservations[i],
            "playerId": players[i]["playerId"],
            "tier": 1,
            "rulesVersion": "v1.0",
        }
        value = direct(
            "player",
            9441,
            "/internal/v1/player-snapshots",
            "POST",
            t,
            request,
            201,
            "q7-" + reservations[i],
        )
        snapshots.append(value)
        m.require(
            direct(
                "player",
                9441,
                "/internal/v1/player-snapshots",
                "POST",
                t,
                request,
                200,
                "q7-" + reservations[i],
            )
            == value,
            "Snapshot replay changed",
        )
    request = {
        "encounterId": reservations[0],
        "playerId": players[0]["playerId"],
        "tier": 1,
        "rulesVersion": "v1.0",
    }
    direct(
        "player",
        9441,
        "/internal/v1/player-snapshots",
        "POST",
        service_tokens[1],
        request,
        403,
        "q7-" + reservations[0],
    )
    direct(
        "player",
        9441,
        "/internal/v1/player-snapshots",
        "POST",
        mint(0, "standing-read"),
        request,
        403,
        "q7-" + reservations[0],
    )
    direct(
        "player",
        9441,
        "/internal/v1/player-snapshots",
        "POST",
        mint(0, "team-snapshot"),
        request,
        401,
        "q7-" + reservations[0],
    )
    note(
        "Real Player filter chain accepted issued snapshot tokens/replay and rejected swapped player, wrong scope and wrong audience"
    )
    team_snapshots = []
    for i in range(2):
        owned = suite.request("/api/v1/collection/me", token=tokens[i])["items"]
        team = suite.request(
            "/api/v1/teams",
            "POST",
            {
                "name": "Delegation proof",
                "monsterIds": [item["monsterId"] for item in owned],
            },
            tokens[i],
            201,
        )
        payload = {
            "encounterId": reservations[i],
            "playerId": players[i]["playerId"],
            "teamId": team["teamId"],
            "expectedTeamVersion": str(team["teamVersion"]),
            "rulesVersion": "v1.0",
        }
        token = mint(i, "team-snapshot")
        snap = direct(
            "collection",
            9442,
            "/internal/v1/team-snapshots",
            "POST",
            token,
            payload,
            201,
        )
        m.require(
            direct(
                "collection",
                9442,
                "/internal/v1/team-snapshots",
                "POST",
                token,
                payload,
                200,
            )
            == snap,
            "Collection snapshot replay changed",
        )
        team_snapshots.append(payload)
    direct(
        "collection",
        9442,
        "/internal/v1/team-snapshots",
        "POST",
        mint(1, "team-snapshot"),
        team_snapshots[0],
        403,
    )
    direct(
        "collection",
        9442,
        "/internal/v1/team-snapshots",
        "POST",
        mint(0, "capture-read"),
        team_snapshots[0],
        403,
    )
    note(
        "Real Collection filter chain accepted issued team-snapshot read scope and rejected swapped player and wrong scope"
    )
    call(
        "/grants/" + grants[0]["grantId"] + "/token",
        "POST",
        {"operation": "admin"},
        400,
    )
    call(
        "/grants/" + grants[0]["grantId"] + "/token",
        "POST",
        {"operation": "player-snapshot", "playerId": players[1]["playerId"]},
        400,
    )
    call(
        "/reservations/" + str(uuid.uuid4()),
        "PUT",
        {"rulesVersion": "v1.0", "userToken": tokens[0][:-8] + "tampered"},
        401,
    )
    call("/reservations/" + reservations[0], credentials=None, expected=401)
    call(
        "/reservations/" + reservations[0],
        credentials={"clientId": "encounter-service", "secret": "incorrect"},
        expected=401,
    )
    call(
        "/reservations/" + reservations[0],
        credentials=None,
        origin="http://127.0.0.1:8099/auth/realms/hollow-parley/encounter-delegations",
        headers={"X-Forwarded-Proto": "https"},
        expected=403,
    )
    suite.request(
        "/auth/realms/hollow-parley/encounter-delegations/reservations/"
        + reservations[0],
        token=tokens[0],
        expected=404,
    )
    note(
        "Unknown operations, forged player input, tampered proof, invalid clients, cleartext and Gateway exposure rejected"
    )
    command("stop-player")
    m.require(
        call("/reservations/" + reservations[0]) == grants[0],
        "Recovery required unavailable Player",
    )
    m.require(
        call("/reservations/" + reservations[0], "PUT", body(0)) == grants[0],
        "Replay required unavailable Player",
    )
    new_reservation = str(uuid.uuid4())
    call("/reservations/" + new_reservation, "PUT", body(0), 503)
    call("/reservations/" + new_reservation, expected=404)
    command("start-player")
    time.sleep(6)
    note(
        "Authenticated recovery and exact replay survived Player outage; fresh grant failed closed without a durable row"
    )
    admin_token = admin_login()
    other_client = admin("clients?clientId=player-service")[0]["id"]
    other_secret = admin("clients/" + other_client + "/client-secret")["value"]
    call(
        "/reservations/" + reservations[0],
        credentials={"clientId": "player-service", "secret": other_secret},
        expected=403,
    )
    admin("users/" + claims(tokens[0])["sub"] + "/logout", "POST")
    call("/reservations/" + str(uuid.uuid4()), "PUT", body(0), 401)
    renewed = mint(0, "player-snapshot")
    m.require(
        claims(renewed)["player_id"] == players[0]["playerId"],
        "Renewal switched player",
    )
    note(
        "Browser logout blocked new reservations while renewing only the existing client-bound grant"
    )
    command("restart-keycloak")
    time.sleep(3)
    m.require(
        call("/reservations/" + reservations[0]) == grants[0],
        "Identity restart lost delegation",
    )
    renewed = mint(0, "player-snapshot")
    direct(
        "player",
        9441,
        "/internal/v1/player-snapshots",
        "POST",
        renewed,
        request,
        200,
        "q7-" + reservations[0],
    )
    note(
        "Keycloak restart using restricted PostgreSQL runtime credentials preserved grant and valid signed recipient replay"
    )
    admin_token = admin_login()
    realm_id = admin("")["id"]
    old_kid = json.loads(
        base64.urlsafe_b64decode(
            renewed.split(".")[0] + "=" * (-len(renewed.split(".")[0]) % 4)
        )
    )["kid"]
    admin(
        "components",
        "POST",
        {
            "name": "delegation-proof-rotation",
            "providerId": "rsa-generated",
            "providerType": "org.keycloak.keys.KeyProvider",
            "parentId": realm_id,
            "config": {
                "priority": ["200"],
                "enabled": ["true"],
                "active": ["true"],
                "algorithm": ["RS256"],
                "keySize": ["2048"],
            },
        },
    )
    rotated = mint(0, "player-snapshot")
    new_kid = json.loads(
        base64.urlsafe_b64decode(
            rotated.split(".")[0] + "=" * (-len(rotated.split(".")[0]) % 4)
        )
    )["kid"]
    m.require(new_kid != old_kid, "Issuer signing key did not rotate")
    direct(
        "player",
        9441,
        "/internal/v1/player-snapshots",
        "POST",
        rotated,
        request,
        200,
        "q7-" + reservations[0],
    )
    note(
        "Real signing-key rotation produced a new kid accepted through recipient JWKS refresh"
    )

    closed = call("/grants/" + grants[1]["grantId"], "DELETE")
    m.require(closed["status"] == "CLOSED", "Close failed")
    m.require(
        call("/grants/" + grants[1]["grantId"], "DELETE") == closed,
        "Repeated close changed metadata",
    )
    call(
        "/grants/" + grants[1]["grantId"] + "/token",
        "POST",
        {"operation": "player-snapshot"},
        403,
    )
    note("Closure was permanent and stopped renewal")
    command("restart-keycloak-short")
    time.sleep(3)
    fresh = suite.login(users[0])
    short_res = str(uuid.uuid4())
    short = call(
        "/reservations/" + short_res,
        "PUT",
        {"rulesVersion": "v1.0", "userToken": fresh},
        201,
    )
    time.sleep(3)
    call(
        "/grants/" + short["grantId"] + "/token",
        "POST",
        {"operation": "player-snapshot"},
        403,
    )
    m.require(
        call("/reservations/" + short_res)["status"] == "EXPIRED",
        "Expired grant reported active",
    )
    note("Fixed delegation expiry survived identity restart and prevented renewal")
    after = [
        suite.request("/api/v1/players/me/state", token=suite.login(u)) for u in users
    ]
    m.require(after == before, "Proof calls changed Player progression")
    report = {
        "result": "PASS",
        "checks": checks,
        "scope": "Real Keycloak extension, PostgreSQL, HTTPS and Player snapshot filter chain; reservation authorization only; no Encounter engine/settlement integration",
        "authoritativeAdmissionProofVerified": False,
        "productionReady": False,
    }
    (options.report_directory / "delegation-provider-proof.json").write_text(
        json.dumps(report, indent=2) + "\n"
    )
    print("Delegation proof passed", flush=True)
except Exception:
    (options.report_directory / "delegation-provider-proof.json").unlink(
        missing_ok=True
    )
    raise SystemExit(
        "Delegation acceptance failed; no success report was written"
    ) from None
