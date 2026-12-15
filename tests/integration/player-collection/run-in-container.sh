#!/bin/sh
set -eu
umask 077
export COLLECTION_TEST_DB_ADMIN_PASSWORD
COLLECTION_TEST_DB_ADMIN_PASSWORD="$(od -An -N24 -tx1 /dev/urandom | tr -d ' \n')"
printf '%s\n' "$COLLECTION_TEST_DB_ADMIN_PASSWORD" > /work/pg-password
initdb -D /work/pgdata --username=postgres --auth=scram-sha-256 --pwfile=/work/pg-password >/dev/null
rm /work/pg-password
pg_ctl -D /work/pgdata -l /work/postgres.log -o '-h 127.0.0.1 -p 5432 -k /tmp' -w start
trap 'pg_ctl -D /work/pgdata -m fast -w stop >/dev/null' EXIT
PGPASSWORD="$COLLECTION_TEST_DB_ADMIN_PASSWORD"
export PGPASSWORD
psql -X -h 127.0.0.1 -U postgres -v ON_ERROR_STOP=1 -c 'CREATE DATABASE player_db'
psql -X -h 127.0.0.1 -U postgres -v ON_ERROR_STOP=1 -c 'CREATE DATABASE collection_db'
psql -X -h 127.0.0.1 -U postgres -d player_db -v ON_ERROR_STOP=1 \
  -f services/player-service/src/test/resources/db/init-player-roles.sql
unset PGPASSWORD

provider=/work/services/collection-service/target/collection-service-0.0.1-SNAPSHOT.jar
sha256sum "$provider" > /work/collection-jar.sha256
java -version 2> /work/java-version.txt
postgres --version > /work/postgres-version.txt
mvn -o -B -ntp -f services/player-service/pom.xml surefire:test \
  -Dtest=CollectionProviderContractTests -Dcollection.provider.contract=true \
  "-Dcollection.provider.jar=$provider" \
  -Dcollection.provider.player-db=jdbc:postgresql://127.0.0.1:5432/player_db \
  -Dcollection.provider.collection-db=jdbc:postgresql://127.0.0.1:5432/collection_db \
  -Dcollection.provider.pg-ctl=/usr/local/bin/pg_ctl -Dcollection.provider.pg-data=/work/pgdata \
  -Dsurefire.reportNameSuffix=exact-provider
