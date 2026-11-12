#!/bin/sh
set -eu
prefix=${SERVICE:?}
if [ "$MODE" = migrate ]; then
    password=$(cat /run/secrets/migration-password)
    export "${prefix}_DB_MIGRATION_PASSWORD=$password"
    exec java "-Dloader.main=$MIGRATION_MAIN" -cp /app/app.jar org.springframework.boot.loader.launch.PropertiesLauncher
fi
password=$(cat /run/secrets/runtime-password)
export "${prefix}_DB_RUNTIME_PASSWORD=$password"
exec java -jar /app/app.jar
