CREATE ROLE player_migrator LOGIN PASSWORD 'migration-test-password';
CREATE ROLE player_runtime LOGIN PASSWORD 'runtime-test-password';
REVOKE TEMPORARY ON DATABASE player_db FROM PUBLIC;
GRANT CONNECT ON DATABASE player_db TO player_migrator;
GRANT CONNECT ON DATABASE player_db TO player_runtime;
CREATE SCHEMA player_service AUTHORIZATION player_migrator;