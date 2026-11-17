import base64
import json
import tempfile
import time
import pathlib
import subprocess
import unittest

ROOT = pathlib.Path(__file__).resolve().parent

class IntegrationConfigurationTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        result = subprocess.run(['docker', 'compose', '--env-file', str(ROOT/'.local/compose.env'),
                                 '-f', str(ROOT/'compose.yaml'), 'config', '--format', 'json'],
                                check=True, capture_output=True, text=True)
        cls.config = json.loads(result.stdout)

    def test_database_volumes_and_credentials_are_separate(self):
        services = self.config['services']
        self.assertNotEqual(services['player-db']['volumes'][0]['source'], services['collection-db']['volumes'][0]['source'])
        for service in ('player', 'collection'):
            self.assertEqual(len(services[service]['secrets']), 1)
            self.assertEqual(services[service]['secrets'][0]['source'], service+'-runtime')
            self.assertEqual(services[service+'-migrate']['secrets'][0]['source'], service+'-migration')
            self.assertNotIn('ports', services[service+'-db'])

    def test_service_https_and_database_peer_verification_are_mandatory(self):
        for service in ('player', 'collection'):
            env = self.config['services'][service]['environment']
            self.assertEqual(env['SERVER_SSL_ENABLED'], 'true')
            self.assertIn('sslmode=verify-full', env[service.upper()+'_DB_URL'])
            self.assertIn('sslrootcert=/trust/database.pem', env[service.upper()+'_DB_URL'])
            self.assertTrue(env[service.upper()+'_OIDC_JWK_SET_URI'].startswith('https://'))
            self.assertIn('trustStore=/trust/trust.p12', env['JAVA_TOOL_OPTIONS'])
        player = self.config['services']['player']['environment']
        self.assertEqual(player['PLAYER_ONBOARDING_COLLECTION_ORIGIN'], 'https://collection:8443')
        self.assertEqual(player['PLAYER_ONBOARDING_COLLECTION_CERTIFICATE'], '/trust/collection.pem')

    def test_collection_uses_pem_inputs_from_its_read_only_tls_mount(self):
        service = self.config['services']['collection']
        env = service['environment']
        self.assertEqual(env['COLLECTION_TLS_CERTIFICATE'], '/tls/server.pem')
        self.assertEqual(env['COLLECTION_TLS_PRIVATE_KEY'], '/tls/server.key')
        self.assertNotIn('SERVER_SSL_KEY_STORE', env)
        mount = next(m for m in service['volumes'] if m['target'] == '/tls')
        self.assertTrue(mount['read_only'])
        self.assertEqual(pathlib.Path(mount['source']), ROOT/'.local/collection')

    def test_migrations_finish_before_runtime_and_secrets_are_not_shared(self):
        for service in ('player', 'collection'):
            runtime = self.config['services'][service]
            self.assertEqual(runtime['depends_on'][service+'-migrate']['condition'], 'service_completed_successfully')
            self.assertTrue(runtime['read_only'])
            self.assertEqual(runtime['cap_drop'], ['ALL'])
            self.assertEqual(runtime['ports'][0]['host_ip'], '127.0.0.1')
            for mount in runtime['volumes']:
                self.assertTrue(mount['read_only'])
                self.assertNotIn('docker.sock', mount['target'])
                self.assertNotIn('identity-signing.key', mount['source'])

    def test_generated_service_token_is_signed_and_short_lived(self):
        encoded = (ROOT/'.local/player-token').read_text().strip()
        header, claims, signature = encoded.split('.')
        def decode(value):
            return base64.urlsafe_b64decode(value+'='*(-len(value)%4))
        payload = json.loads(decode(claims))
        self.assertEqual(payload['iss'], 'https://identity:8443')
        self.assertEqual(payload['azp'], 'player-service')
        self.assertEqual(payload['aud'], ['collection-service', 'collection-service-internal'])
        self.assertEqual(payload['scope'], 'collection:starter-grant:write')
        self.assertLessEqual(payload['exp']-payload['iat'], 301)
        public = subprocess.check_output(['openssl', 'rsa', '-in', str(ROOT/'.local/identity-signing.key'), '-pubout'], stderr=subprocess.DEVNULL)
        with tempfile.TemporaryDirectory() as directory:
            key = pathlib.Path(directory)/'public.pem'; key.write_bytes(public)
            sig = pathlib.Path(directory)/'signature'; sig.write_bytes(decode(signature))
            command = ['openssl', 'dgst', '-sha256', '-verify', str(key), '-signature', str(sig)]
            self.assertEqual(subprocess.run(command, input=(header+'.'+claims).encode(), capture_output=True).returncode, 0)
            self.assertNotEqual(subprocess.run(command, input=(header+'.'+claims+'tampered').encode(), capture_output=True).returncode, 0)

    def test_database_plaintext_network_connections_are_rejected(self):
        policy = (ROOT/'pg_hba.conf').read_text()
        self.assertIn('hostnossl all all all reject', policy)
        self.assertIn('hostssl all all all scram-sha-256', policy)

if __name__ == '__main__':
    unittest.main()
