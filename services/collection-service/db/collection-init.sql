\getenv database_name POSTGRES_DB
\getenv bootstrap_user POSTGRES_USER
\getenv migration_user COLLECTION_DB_MIGRATION_USER
\getenv migration_password COLLECTION_DB_MIGRATION_PASSWORD
\getenv runtime_user COLLECTION_DB_RUNTIME_USER
\getenv runtime_password COLLECTION_DB_RUNTIME_PASSWORD

SELECT :'bootstrap_user' <> :'migration_user'
   AND :'bootstrap_user' <> :'runtime_user'
   AND :'migration_user' <> :'runtime_user' AS roles_are_distinct
\gset

\if :roles_are_distinct
CREATE ROLE :"migration_user" LOGIN PASSWORD :'migration_password'
    NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS;
CREATE ROLE :"runtime_user" LOGIN PASSWORD :'runtime_password'
    NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS;

REVOKE ALL ON DATABASE :"database_name" FROM PUBLIC;
GRANT CONNECT ON DATABASE :"database_name" TO :"migration_user";
GRANT CONNECT ON DATABASE :"database_name" TO :"runtime_user";
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
CREATE SCHEMA collection_service AUTHORIZATION :"migration_user";
\else
\echo Bootstrap, migration, and runtime role names must be distinct.
\quit 1
\endif
