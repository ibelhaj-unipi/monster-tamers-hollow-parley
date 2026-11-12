#!/bin/sh
set -eu
install -d -o postgres -g postgres -m 700 /var/lib/postgresql/tls
install -o postgres -g postgres -m 600 /fixture/server.key /var/lib/postgresql/tls/server.key
install -o postgres -g postgres -m 644 /fixture/server.pem /var/lib/postgresql/tls/server.pem
export "${SERVICE}_DB_MIGRATION_PASSWORD=$(cat /run/secrets/migration-password)"
export "${SERVICE}_DB_RUNTIME_PASSWORD=$(cat /run/secrets/runtime-password)"
exec /usr/local/bin/docker-entrypoint.sh postgres -c ssl=on -c ssl_cert_file=/var/lib/postgresql/tls/server.pem -c ssl_key_file=/var/lib/postgresql/tls/server.key -c password_encryption=scram-sha-256 -c hba_file=/etc/postgresql/integration-hba.conf
