# Collection Service

The currently enabled HTTP surface is limited to the authenticated species catalogue and public health check. Collection reads, team edits, starter grants, encounter captures, and team snapshots remain disabled until the identity and source-bound service contracts listed in `docs/collection-service/requests-to-other-owners.md` are implemented.

## HTTPS and Compose

The service listens on HTTPS port `8443` only. Before `docker compose up`, create a self-signed certificate outside the repository with a `DNS:collection-service` subject alternative name. For example, with OpenSSL:

```text
openssl req -x509 -newkey rsa:3072 -nodes -days 365 -keyout collection-tls-key.pem -out collection-tls-cert.pem -subj "/CN=collection-service" -addext "subjectAltName=DNS:collection-service"
```

Store both files outside the repository and trust/pin the certificate at Gateway. Configure these values in the untracked root `.env` file:

- `COLLECTION_DB_NAME`, `COLLECTION_DB_ADMIN_USER`, `COLLECTION_DB_ADMIN_PASSWORD`
- `COLLECTION_DB_MIGRATION_USER`, `COLLECTION_DB_MIGRATION_PASSWORD`
- `COLLECTION_DB_RUNTIME_USER`, `COLLECTION_DB_RUNTIME_PASSWORD`
- `COLLECTION_OIDC_ISSUER`, `COLLECTION_OIDC_JWK_SET_URI`, `COLLECTION_OIDC_AUDIENCE`
- `COLLECTION_TLS_CERT_FILE`, `COLLECTION_TLS_KEY_FILE`

The certificate and private key are mounted as Compose secrets at `/run/secrets/collection-tls-cert` and `/run/secrets/collection-tls-key`; they must be readable by container UID/GID `10001`. Keep both files out of Git. The service has no published host port; Gateway and backend containers reach it at `https://collection-service:8443`. Gateway must trust the configured self-signed certificate.

The runtime and one-shot migrator use separate database roles. The runtime role cannot change the catalogue schema or update owned Bonds; mutations remain disabled until the trusted source-bound contracts are implemented. PostgreSQL, service, and migrator images use pinned versions/digests and the Java containers run as UID/GID `10001`.

## Tests

From this directory, run `./mvnw test` (or `mvnw.cmd test` on Windows). Controller/security tests are MockMvc tests. Migration and persistence tests use disposable PostgreSQL Testcontainers and require a working Docker environment.

## API

See [`docs/openapi/collection-service.yaml`](../../docs/openapi/collection-service.yaml). The species list uses required positive `limit` and an opaque `cursor`; species DTOs include species/content version, base attributes, habitat, trait and rarity. Errors use `{code,message,retryable,correlationId}`.

The [Postman collection](../../docs/tests/collection-service/collection-service.postman_collection.json) contains valid and invalid request checks for every enabled HTTP route. Set its JWT and base URL variables and trust the service certificate before running it.
