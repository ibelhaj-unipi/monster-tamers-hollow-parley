#!/usr/bin/env python3
"""Verify Compose identity and database security without claiming application integration."""
from pathlib import Path
import subprocess
import time

ROOT = Path(__file__).resolve().parent
COMPOSE = ['docker', 'compose', '--env-file', str(ROOT/'.local/compose.env'), '-f', str(ROOT/'compose.yaml')]

def execute(service, command):
    return subprocess.run(COMPOSE+['exec', '-T', service, 'sh', '-c', command], capture_output=True, text=True)

def verify():
    for service in ('player', 'collection'):
        database = service+'-db'
        deadline = time.monotonic()+60
        while execute(database, 'pg_isready -U bootstrap -d '+service+'_db').returncode:
            if time.monotonic() > deadline:
                raise AssertionError(database+' failed to become ready')
            time.sleep(.2)
        credentials = 'export PGPASSWORD="$(cat /run/secrets/runtime-password)"; '
        connection = f'host={database} user={service}_runtime dbname={service}_db sslmode=verify-full sslrootcert=/fixture/server.pem'
        secure = execute(database, credentials+f'psql "{connection}" -Atc "SELECT current_user,ssl FROM pg_stat_ssl WHERE pid=pg_backend_pid()"')
        if secure.returncode or secure.stdout.strip() != service+'_runtime|t':
            raise AssertionError('TLS runtime connection failed: '+secure.stderr)
        plaintext = execute(database, credentials+f'psql "{connection} sslmode=disable" -Atc "SELECT 1"')
        if plaintext.returncode == 0 or not any(word in plaintext.stderr for word in ('rejects connection', 'no encryption', 'no pg_hba.conf entry')):
            raise AssertionError('Plaintext database connection was not rejected: '+plaintext.stderr)
        wrong = execute(database, credentials+f'psql "{connection} host=wrong.invalid hostaddr=127.0.0.1" -Atc "SELECT 1"')
        if wrong.returncode == 0 or 'certificate' not in wrong.stderr:
            raise AssertionError('Wrong database hostname was not rejected: '+wrong.stderr)
        ddl = execute(database, credentials+f'psql "{connection}" -v ON_ERROR_STOP=1 -Atc "CREATE TABLE public.integration_forbidden(id integer)"')
        if ddl.returncode == 0 or 'permission denied' not in ddl.stderr:
            raise AssertionError('Runtime DDL permission was not rejected: '+ddl.stderr)
        print(database+': verified peer certificate, TLS, runtime role, plaintext/hostname rejection and denied DDL')
    identity_check = '''python - <<'PYTHON'
import json, ssl, urllib.request, urllib.error
url='https://identity:8443/jwks'
with urllib.request.urlopen(url,context=ssl.create_default_context(cafile='/fixture/server.pem')) as response:
    assert json.load(response)['keys'][0]['kty']=='RSA'
try:
    urllib.request.urlopen(url,context=ssl.create_default_context())
except urllib.error.URLError as error:
    assert isinstance(error.reason,ssl.SSLCertVerificationError)
else:
    raise AssertionError('Untrusted identity certificate was accepted')
PYTHON'''
    checked = execute('identity', identity_check)
    if checked.returncode:
        raise AssertionError('HTTPS JWKS verification failed: '+checked.stderr)
    print('identity: trusted HTTPS JWKS passed; untrusted certificate rejected')
    print('Compose foundation verified. Application runtime and starter integration are separate checks.')

if __name__ == '__main__':
    verify()
