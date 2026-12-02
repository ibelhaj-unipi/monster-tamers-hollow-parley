"""Generate test-only RS256 bearer headers and a static JWKS HTTP response."""

import base64
import json
import subprocess
import sys
import time
from pathlib import Path


def encoded(data):
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode("ascii")


def json_part(value):
    return encoded(json.dumps(value, separators=(",", ":")).encode())


def openssl(*arguments, data=None):
    return subprocess.run(
        ["openssl", *arguments], input=data, stdout=subprocess.PIPE,
        stderr=subprocess.PIPE, check=True,
    ).stdout


def prepare(directory, issuer, player_audience, collection_audience):
    signing_key = directory / "jwt-signing.key"
    openssl("genrsa", "-out", str(signing_key), "2048")
    modulus = openssl("rsa", "-in", str(signing_key), "-noout", "-modulus").strip().split(b"=", 1)[1]
    jwks = json.dumps({"keys": [{
        "kty": "RSA", "kid": "player-smoke", "use": "sig", "alg": "RS256",
        "n": encoded(bytes.fromhex(modulus.decode("ascii"))),
        "e": encoded((65537).to_bytes(3, "big")),
    }]}).encode()
    (directory / "jwks").mkdir()
    response = directory / "jwks" / "keys"
    response.write_bytes(
        b"HTTP/1.0 200 OK\r\nContent-Type: application/json\r\n"
        + f"Content-Length: {len(jwks)}\r\n\r\n".encode() + jwks
    )
    response.chmod(0o444)
    response.parent.chmod(0o755)

    header = json_part({"alg": "RS256", "kid": "player-smoke", "typ": "JWT"})
    now = int(time.time())
    for name, subject, token_audience in (
        ("owner", "compose-player-owner", [player_audience, collection_audience]),
        ("peer", "compose-player-peer", [player_audience, collection_audience]),
        ("player-only", "compose-player-peer", player_audience),
        ("collection-only", "compose-player-peer", collection_audience),
        ("wrong-audience", "compose-player-owner", "unexpected-audience"),
    ):
        claims = json_part({
            "iss": issuer, "sub": subject, "aud": token_audience, "azp": "hollow-parley-web",
            "iat": now, "exp": now + 600,
        })
        payload = f"{header}.{claims}"
        signature = openssl("dgst", "-sha256", "-sign", str(signing_key), data=payload.encode())
        (directory / f"{name}.headers").write_text(
            f"Authorization: Bearer {payload}.{encoded(signature)}\n"
        )
    signing_key.unlink()


if __name__ == "__main__":
    prepare(Path(sys.argv[1]), sys.argv[2], sys.argv[3], sys.argv[4])
