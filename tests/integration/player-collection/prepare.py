#!/usr/bin/env python3
"""Generate disposable PKI and short-lived test tokens; never use real identity credentials."""
import argparse
import base64
import json
import os
from pathlib import Path
import secrets
import subprocess
import time

ROOT = Path(__file__).resolve().parent
LOCAL = ROOT / '.local'

def run(*args):
    return subprocess.run(args, check=True, capture_output=True).stdout

def b64(value):
    return base64.urlsafe_b64encode(value).rstrip(b'=').decode()

def token(subject, client, audience, scope=None):
    now = int(time.time())
    claims = dict(iss='https://identity:8443', sub=subject, azp=client, aud=audience, iat=now-1, exp=now+300)
    if scope:
        claims['scope'] = scope
    unsigned = '.'.join(b64(json.dumps(value, separators=(',', ':')).encode()) for value in
                        ({'alg': 'RS256', 'kid': 'disposable-integration'}, claims)).encode()
    signed = subprocess.run(['openssl', 'dgst', '-sha256', '-sign', str(LOCAL/'identity-signing.key')],
                            input=unsigned, check=True, capture_output=True).stdout
    return unsigned.decode()+'.'+b64(signed)

def refresh():
    profiles = {
        'player-token': ('player-account', 'player-service', ['collection-service', 'collection-service-internal'], 'collection:starter-grant:write'),
        'collection-token': ('collection-account', 'collection-service', ['player-test', 'player-service-internal'], 'player:onboarding:read'),
        'user-token': ('alice', 'hollow-parley-web', ['player-test', 'collection-service'], None),
    }
    for name, args in profiles.items():
        (LOCAL/name).write_text(token(*args))
        os.chmod(LOCAL/name, 0o640)

def prepare():
    if (LOCAL/'compose.env').exists():
        raise SystemExit('Existing environment preserved. Use --refresh-tokens, or remove only the disposable .local directory.')
    LOCAL.mkdir(exist_ok=True, mode=0o750)
    os.chmod(LOCAL, 0o750)
    passwords = {}
    for name in ('identity', 'player', 'collection', 'player-db', 'collection-db'):
        directory = LOCAL/name
        directory.mkdir(mode=0o750)
        os.chmod(directory, 0o750)
        run('openssl', 'req', '-x509', '-newkey', 'rsa:2048', '-nodes', '-days', '2', '-subj', f'/CN={name}',
            '-addext', f'subjectAltName=DNS:{name},DNS:localhost,IP:127.0.0.1',
            '-addext', 'basicConstraints=critical,CA:FALSE', '-addext', 'extendedKeyUsage=serverAuth',
            '-keyout', str(directory/'server.key'), '-out', str(directory/'server.pem'))
        password = secrets.token_urlsafe(24)
        passwords[f'{name.upper()}_TLS_PASSWORD'.replace('-', '_')] = password
        run('openssl', 'pkcs12', '-export', '-in', str(directory/'server.pem'), '-inkey', str(directory/'server.key'),
            '-out', str(directory/'server.p12'), '-passout', 'pass:'+password)
        for file in directory.iterdir():
            os.chmod(file, 0o640)
    run('openssl', 'genpkey', '-algorithm', 'RSA', '-pkeyopt', 'rsa_keygen_bits:2048', '-out', str(LOCAL/'identity-signing.key'))
    os.chmod(LOCAL/'identity-signing.key', 0o600)
    modulus = run('openssl', 'rsa', '-in', str(LOCAL/'identity-signing.key'), '-noout', '-modulus').decode().strip().split('=', 1)[1]
    jwk = dict(kty='RSA', use='sig', alg='RS256', kid='disposable-integration', n=b64(bytes.fromhex(modulus)), e='AQAB')
    (LOCAL/'identity'/'jwks.json').write_text(json.dumps({'keys': [jwk]}))
    os.chmod(LOCAL/'identity'/'jwks.json', 0o640)
    trustpass = secrets.token_urlsafe(24)
    for peer in ('identity', 'player'):
        run('keytool', '-importcert', '-noprompt', '-alias', peer, '-file', str(LOCAL/peer/'server.pem'),
            '-keystore', str(LOCAL/'trust.p12'), '-storetype', 'PKCS12', '-storepass', trustpass)
    (LOCAL/'peers.pem').write_bytes(b''.join((LOCAL/peer/'server.pem').read_bytes() for peer in ('player', 'collection')))
    os.chmod(LOCAL/'trust.p12', 0o640)
    for service in ('player', 'collection'):
        for role in ('bootstrap', 'migration', 'runtime'):
            file = LOCAL/f'{service}-{role}-password'
            file.write_text(secrets.token_urlsafe(32));os.chmod(file, 0o640)
    passwords.update(FIXTURE_GID=str(os.getgid()), TRUST_PASSWORD=trustpass)
    (LOCAL/'compose.env').write_text(''.join(f'{key}={value}\n' for key, value in passwords.items()))
    os.chmod(LOCAL/'compose.env', 0o600)
    refresh()
    print('Generated isolated test credentials in ignored .local/. Tokens expire in five minutes.')

if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--refresh-tokens', action='store_true')
    args = parser.parse_args()
    if args.refresh_tokens:
        refresh()
    else:
        prepare()
