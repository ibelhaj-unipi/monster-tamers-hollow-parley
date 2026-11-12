#!/usr/bin/env python3
"""Strict checks against the Compose executables. Missing starter support is a failure."""
import argparse
from concurrent.futures import ThreadPoolExecutor
import json
import ssl
import subprocess
import time
import urllib.error
import urllib.request
import uuid
from pathlib import Path

ROOT = Path(__file__).resolve().parent
COMPOSE = ['docker', 'compose', '--env-file', str(ROOT/'.local/compose.env'), '-f', str(ROOT/'compose.yaml')]
TLS = ssl.create_default_context(cafile=str(ROOT/'.local/peers.pem'))

class NoRedirects(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None

HTTP = urllib.request.build_opener(NoRedirects(), urllib.request.HTTPSHandler(context=TLS))

def origin(service):
    address = subprocess.check_output(COMPOSE+['port', service, '8443'], text=True).strip()
    return 'https://'+address

def request(service, method, path, token=None, body=None, key=None):
    headers = {'Content-Type': 'application/json'}
    if token:
        headers['Authorization'] = 'Bearer '+token
    if key:
        headers['Idempotency-Key'] = key
    req = urllib.request.Request(origin(service)+path, method=method, headers=headers,
                                 data=None if body is None else json.dumps(body).encode())
    try:
        with HTTP.open(req, timeout=10) as reply:
            return reply.status, reply.read()
    except urllib.error.HTTPError as error:
        return error.code, error.read()

def require(condition, message):
    if not condition:
        raise AssertionError(message)

def run(smoke):
    user = (ROOT/'.local/user-token').read_text().strip()
    service = (ROOT/'.local/player-token').read_text().strip()
    require(request('player', 'GET', '/api/v1/health')[0] == 200, 'Player HTTPS health')
    require(request('collection', 'GET', '/api/v1/health')[0] == 200, 'Collection HTTPS health')
    status, catalogue = request('collection', 'GET', '/api/v1/species', user)
    require(status == 200, f'Authenticated catalogue HTTP {status}')
    names = {item['name'] for item in json.loads(catalogue)['items']}
    require({'Mossgrum', 'Quillwick', 'Glimmoth'} <= names, 'Approved starter catalogue')
    require(request('player', 'POST', '/api/v1/players/me', user)[0] in (200, 201), 'Provision player')
    require(request('player', 'PUT', '/api/v1/players/me/charter', user, {'charter': 'MEDIATOR'})[0] in (200, 201), 'Select Charter')
    status, ack = request('player', 'POST', '/api/v1/players/me/onboarding', user, {'rulesVersion': 'v1.0'}, 'compose-onboarding')
    require(status == 202, f'Onboarding acknowledgement HTTP {status}')
    state = json.loads(request('player', 'GET', '/api/v1/players/me/state', user)[1])
    if smoke:
        require(state['onboardingStatus'] in ('PENDING', 'READY'), 'Recoverable onboarding status')
        print('Foundation smoke passed: verified HTTPS, catalogue, provisioning, Charter and onboarding acknowledgement. Starter allocation was NOT verified.')
        return
    path = f"/internal/v1/players/{state['playerId']}/starter-grant"
    command = {'grantId': json.loads(ack)['onboardingId'], 'rulesVersion': 'v1.0',
               'starterPolicyDigest': '74b5c2155886f520e9dd24b5ae1dba9681386d521d46425f961a0ebfc5d7c586'}
    for denied in (None, user):
        require(request('collection', 'PUT', path, denied, command)[0] in (401, 403), 'Reject non-service grant')
    status, receipt = request('collection', 'PUT', path, service, command)
    require(status in (200, 201), f'BLOCKED: approved Collection starter endpoint returned HTTP {status}; no starter integration success')
    parsed = json.loads(receipt)
    require(parsed['playerId'] == state['playerId'], 'Receipt owner')
    for key, value in command.items():
        require(parsed[key] == value, 'Receipt intent binding: '+key)
    require(len(parsed['starters']) == 3 and {x['species'] for x in parsed['starters']} == {'Mossgrum', 'Quillwick', 'Glimmoth'}
            and all(x['initialBond'] == 1 for x in parsed['starters']), 'Fixed starters and initial Bond 1')
    require(parsed.get('receiptId') and parsed.get('collectionVersion') and parsed.get('committedAt'), 'Complete receipt identity')
    with ThreadPoolExecutor(max_workers=8) as pool:
        for result in pool.map(lambda _: request('collection', 'PUT', path, service, command), range(12)):
            require(result[0] == 200 and json.loads(result[1]) == parsed, 'Concurrent immutable receipt replay')
    conflicting = dict(command, grantId=str(uuid.uuid4()))
    require(request('collection', 'PUT', path, service, conflicting)[0] == 409, 'Reject changed grant identity')
    for component in ('collection', 'collection-db', 'player-db', 'player'):
        subprocess.run(COMPOSE+['restart', component], check=True, capture_output=True)
        deadline = time.monotonic()+60
        while True:
            try:
                result = request('collection', 'PUT', path, service, command)
                if result[0] == 200 and json.loads(result[1]) == parsed:
                    break
            except (OSError, urllib.error.URLError):
                pass
            require(time.monotonic() < deadline, f'Immutable receipt recovery after {component} restart')
            time.sleep(.2)
    deadline = time.monotonic()+30
    while json.loads(request('player', 'GET', '/api/v1/players/me/state', user)[1])['onboardingStatus'] != 'READY':
        require(time.monotonic() < deadline, 'Player must reach READY from verified Collection receipt')
        time.sleep(.2)
    print('Real provider starter, replay, concurrency and restart acceptance passed.')

if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--foundation-smoke', action='store_true', help='Limited health/catalogue/provisioning checks; does not certify starter integration')
    run(parser.parse_args().foundation_smoke)
