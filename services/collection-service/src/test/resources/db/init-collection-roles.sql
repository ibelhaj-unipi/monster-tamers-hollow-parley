CREATE ROLE collection_migrator LOGIN PASSWORD 'migration-test-password';
CREATE ROLE collection_runtime LOGIN PASSWORD 'runtime-test-password';
REVOKE TEMPORARY ON DATABASE collection_db FROM PUBLIC;
GRANT CONNECT ON DATABASE collection_db TO collection_migrator;
GRANT CONNECT ON DATABASE collection_db TO collection_runtime;
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
CREATE SCHEMA collection_service AUTHORIZATION collection_migrator;
