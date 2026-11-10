# ADR-0002 — Certificate and trust design

| | |
|---|---|
| **Status** | PROPOSED — awaiting team approval (DRAFT-29) |
| **Owner** | ASAD (Workstream D — Gateway/Keycloak/Vue) |
| **Required reviewers** | IHEB (Compose/CI coordination, Player), YOUNES (Collection), KUMAR (Encounter) |
| **Requirements** | TR-15, TR-17; supports TR-01, TR-02, TR-05, TR-13, TR-14 |
| **Builds on** | [ADR-0001 identity and token policy](adr-0001-identity-and-token-policy.md) (PR #5); rulebook v1.0 §2 and §8.1 ("all TLS certificates are verified") |
| **Unblocks** | DRAFT-30 (Gateway HTTPS), DRAFT-42–44 (service and database TLS), DRAFT-45 (every inter-service hop), DRAFT-48 (Gateway and Keycloak in Compose), DRAFT-36 (Locust) |

> This ADR is a design only. It adds no certificates, keys, Compose services or code. The course Security lab specification isn't in this repository, so §11 lists what it might change.

## 1. Context

TR-15 requires that **all communication uses HTTPS/TLS** and that **each microservice uses self-signed certificates**. Rulebook §8.1 adds that every TLS certificate is verified: no `trust-all` setting and no disabled hostname checks.

Constraints from the rest of the project:

- `docker compose up` must start the whole backend from a clean checkout (TR-01). Certificates therefore can't be a manual pre-step.
- Private keys and secrets must never be committed (team handover; backlog DRAFT-29 acceptance criteria).
- Every container runs as non-root (TR-14). Player already runs as UID/GID `10001`, and Postgres as the image's `postgres` user.
- The Vue frontend runs outside Docker and calls `https://localhost:8443` (TR-05; ADR-0001 §4). The browser must trust that certificate without the user clicking through warnings, because a cross-origin `fetch` can't bypass an untrusted certificate anyway.
- Today nothing uses TLS: Player has no server TLS, and its JDBC URL is plain `jdbc:postgresql://player-postgres:5432/...`.

## 2. Decision summary

1. **One local root CA per environment, created by the stack itself.** A one-shot `pki-init` container generates a self-signed root CA on first start and issues one leaf certificate per TLS server. This is how we meet "each microservice uses self-signed certificates": every service certificate chains to our own self-signed root, not to a public CA. See §11 Q1 for the literal reading.
2. **Nothing secret is committed.** Keys are generated at runtime into Docker volumes. Each server mounts **only its own** key, and the CA private key lives in a volume that only `pki-init` mounts.
3. **The CA is name-constrained** to the hostnames this stack uses. If a developer's machine trusts the CA and its key ever leaks, the key still can't be used to impersonate real websites.
4. **Every client verifies the chain and the hostname.** There's no plain-HTTP listener and no `verify=false`, `trust-all` or `sslmode=require`-without-verification anywhere: `verify-full` for Postgres, hostname verification for HTTPS.
5. **Short-lived leaves and automatic re-issue.** Leaves last 90 days and are re-issued by `pki-init` on startup when fewer than 30 days remain. "Revocation" means re-issuing; compromise of the CA means regenerating the whole PKI.
6. **Server-authenticated TLS only, no mutual TLS.** Caller identity between services comes from the client-credentials JWTs in ADR-0001, so TLS client certificates aren't required.

## 3. Endpoint and hop inventory

### 3.1 TLS servers (one leaf certificate each)

| Server (Compose service) | Port (container) | SANs | Published to host? | Configured by |
|---|---|---|---|---|
| `gateway` | 8443 | `localhost`, `127.0.0.1`, `::1`, `gateway` | **Yes**, `localhost:8443` only | ASAD (DRAFT-30) |
| `keycloak` | 8443 | `keycloak` | No (reached via Gateway `/auth`) | ASAD (DRAFT-48) |
| `player-service` | 8443 | `player-service` | No | IHEB (DRAFT-42) |
| `collection-service` | 8443 | `collection-service` | No | YOUNES (DRAFT-43) |
| `encounter-service` | 8443 | `encounter-service` | No | KUMAR (DRAFT-44) |
| `player-postgres` | 5432 | `player-postgres` | No | IHEB (DRAFT-42) |
| `collection-postgres` | 5432 | `collection-postgres` | No | YOUNES (DRAFT-43) |
| `encounter-postgres` | 5432 | `encounter-postgres` | No | KUMAR (DRAFT-44) |
| `keycloak-postgres` | 5432 | `keycloak-postgres` | No | ASAD (DRAFT-48) |

The names follow the existing `player-*` pattern in `compose.yaml`. If a service is named differently when it's added, update this table and its SAN in the same PR.

### 3.2 Hops (every one verifies chain + hostname)

| # | Client → Server | Purpose | Client trust configured by |
|---|---|---|---|
| H1 | Browser (Vue) → `gateway` | All API calls and Keycloak login pages | Each developer's OS/browser trust store (§7) |
| H2 | Locust (host) → `gateway` | Performance tests (TR-13) | `ca.crt` passed to the Locust/HTTP client |
| H3 | Postman/Bruno (host) → `gateway` | Integration collections | `ca.crt` configured in the collection runner |
| H4 | `gateway` → `keycloak` | Proxy `/auth/**` | ASAD |
| H5 | `gateway` → `player-service`, `collection-service`, `encounter-service` | Route `/api/v1/**` | ASAD |
| H6 | `player-service`, `collection-service`, `encounter-service`, `gateway` → `keycloak` | JWKS fetch; client-credentials token requests | Each service owner |
| H7 | `encounter-service` → `collection-service` | Team snapshots, capture commands and receipts (§8.3) | KUMAR |
| H8 | `encounter-service` → `player-service` | Player snapshots, Standing commands and receipts | KUMAR |
| H9 | `player-service` → `collection-service` | Starter grant; capture-receipt verification | IHEB |
| H10 | each service → its own Postgres | Persistence | Each service owner |
| H11 | `keycloak` → `keycloak-postgres` | Keycloak persistence | ASAD |

This table is the **hop inventory** DRAFT-45 tests against. A new hop isn't allowed in Compose until it's added here.

## 4. PKI hierarchy and certificate profiles

```
Hollow Parley Local Root CA  (self-signed, name-constrained, 2 years)
 ├── gateway                (leaf, 90 days)
 ├── keycloak               (leaf, 90 days)
 ├── player-service         (leaf, 90 days)
 ├── collection-service     (leaf, 90 days)
 ├── encounter-service      (leaf, 90 days)
 ├── player-postgres        (leaf, 90 days)
 ├── collection-postgres    (leaf, 90 days)
 ├── encounter-postgres     (leaf, 90 days)
 └── keycloak-postgres      (leaf, 90 days)
```

There's no intermediate CA. At this scale it would add files without adding protection, because the root key is already isolated to one volume.

| Field | Root CA | Leaf |
|---|---|---|
| Key | ECDSA P-256 | ECDSA P-256, a new key on every issue |
| Signature | ecdsa-with-SHA256 | ecdsa-with-SHA256 |
| Subject CN | `Hollow Parley Local Root CA <env-id>` | Compose service name |
| Validity | 730 days | 90 days |
| Basic Constraints | `CA:TRUE, pathlen:0` (critical) | `CA:FALSE` (critical) |
| Key Usage | `keyCertSign, cRLSign` (critical) | `digitalSignature` (critical) |
| Extended Key Usage | — | `serverAuth` |
| Subject Alternative Name | — | Exactly the SANs in §3.1 |
| Name Constraints (critical) | Permitted DNS: `localhost` and the nine service names in §3.1. Permitted IP: `127.0.0.1/32`, `::1/128` | — |

`<env-id>` is a random suffix generated with the CA. Every developer's CA therefore has a distinct name, which makes stale trust entries easy to find and remove.

If a future check shows a client in our stack rejecting ECDSA or name constraints, fall back to RSA-3072 for that certificate. Record the exception here; don't weaken verification.

## 5. Provisioning (`pki-init`)

A one-shot Compose service `pki-init`:

- Built from a small, digest-pinned image containing `openssl` and a script at `infrastructure/certificates/pki-init.sh` (added in DRAFT-48).
- Runs as non-root (`user: "10002:10002"`), `read_only: true`, `cap_drop: [ALL]` and `no-new-privileges`, matching Player's hardening.
- Is idempotent. On each start it:
  1. creates the root CA only if `pki-ca` is empty
  2. for each server in §3.1, issues a leaf if none exists, if the SANs differ from the inventory, or if fewer than 30 days remain
  3. writes `ca.crt` into every server and client volume
  4. exits 0

Every TLS server and client in Compose `depends_on: pki-init: condition: service_completed_successfully`, the same pattern the Player migrator already uses.

**Volume layout (one volume per consumer, so no container can read another's key):**

| Volume | Contents | Mounted by |
|---|---|---|
| `pki-ca` | `ca.key` (0400), `ca.crt`, serial/index | `pki-init` **only** |
| `pki-public` | `ca.crt` | `pki-init` (rw); every client read-only |
| `pki-<server>` (one per §3.1 row) | `tls.crt` (leaf + CA chain), `tls.key` (0440, group = server's GID) | `pki-init` (rw); that server only, read-only |

- **Group ownership:** `pki-init` writes each key with the consuming container's group ID and mode `0440`, and the consumer runs with that group. The non-root `pki-init` can do this without `chown` because its supplementary groups include each target GID, defined in Compose `group_add`.
- **Postgres images:** Postgres refuses a key that isn't owned by its own user with mode `0600`. Its container start command therefore copies `tls.key` from the read-only mount into its private `tmpfs`, `chmod 600`s it, then starts Postgres with `ssl=on` pointing at the copy. The details belong to DRAFT-42–44, but the key never leaves that container.

**Why runtime generation instead of committed test certificates:** committed keys would violate the no-keys-in-Git rule, and a key everyone shares is a key anyone can use against any developer who trusts it. Generating at runtime gives every checkout its own CA.

## 6. Server and client configuration rules

**Servers**

- **Spring services and the Gateway:** HTTPS only on 8443 via a Spring Boot PEM SSL bundle (`tls.crt` / `tls.key`), with **no HTTP connector**. Enable SSL bundle reload-on-rewrite where the Boot version supports it, so re-issued leaves are picked up without a rebuild.
- **TLS versions:** TLS 1.3 and 1.2 only; TLS 1.0/1.1 and SSLv3 disabled. Use the JDK default cipher suites for those versions; don't hand-tune them.
- **Keycloak:** `KC_HTTPS_CERTIFICATE_FILE` / `KC_HTTPS_CERTIFICATE_KEY_FILE` from its volume, and `KC_HTTP_ENABLED=false`.
- **Postgres:** `ssl=on`, `ssl_min_protocol_version=TLSv1.2`. `pg_hba.conf` accepts only `hostssl` lines for remote connections, so plain `host` connections are rejected.

**Clients**

- **JVM services:** an SSL bundle whose truststore is `pki-public/ca.crt`. It's used by every outbound HTTP client: Gateway routes, inter-service REST clients and the JWT decoder's JWKS fetch. **Hostname verification stays on**, with no custom `HostnameVerifier` and no `InsecureTrustManager`.
- **JDBC:** `sslmode=verify-full&sslrootcert=/pki-public/ca.crt` on every `*_DB_URL`. Never `require` or `prefer`, which encrypt without verifying the server.
- **Locust, Postman and Bruno:** point the CA bundle setting at an exported `ca.crt` (for example `REQUESTS_CA_BUNDLE` for Python). `verify=False` is not allowed in committed tests.
- **Fail closed:** a client that can't load its truststore must fail to start, not fall back to the JDK default store or plain HTTP.

**Rules for the repository**

- No `trust-all`, `insecure`, `verify=False`, `-k`/`--insecure`, `sslmode=disable|allow|prefer|require` or `http://` service URLs in committed config or tests. CI should grep for these (DRAFT-37).
- `.gitignore` excludes private key and keystore files (`*.key`, `*.p12`, `*.pfx`, `*.jks`) and the local export folder `/.local-pki/`.

## 7. Browser and host trust (H1–H3)

Developers export the **public** CA certificate once per fresh PKI:

```sh
docker compose cp pki-init:/pki-public/ca.crt ./.local-pki/ca.crt
```

Then they trust it on their own machine. The README gets per-OS steps in DRAFT-39; for example, on Windows the current-user root store is enough, with no admin rights needed:

```sh
certutil -user -addstore Root .local-pki/ca.crt
```

Firefox uses its own certificate store unless enterprise roots are enabled, so the README covers that too.

- The CA's Name Constraints (§4) limit what a trusted dev CA can vouch for.
- When the PKI is regenerated (§8), developers remove the old CA (named by its `<env-id>`) and import the new one.
- The Vue dev server itself stays on `http://localhost:5173`. Only its API calls need HTTPS, and they go to the Gateway (ADR-0001 §7).

## 8. Expiry, rotation, revocation and invalid-certificate behaviour

| Event | Behaviour |
|---|---|
| Leaf has fewer than 30 days left | `pki-init` re-issues it on the next `docker compose up` with a new key. Servers reload (SSL bundle reload) or restart. Clients are unaffected because the CA is unchanged. |
| Leaf expired (stack left running past 90 days) | Clients reject the connection (fail closed). Recovery: `docker compose up` again, which re-runs `pki-init`. |
| Root CA has fewer than 60 days left | `pki-init` logs a warning on every run. Rotating it means regenerating the PKI (below). |
| Suspected key compromise, leaf | Delete that server's `pki-<server>` volume and `docker compose up`. A new key is issued. |
| Suspected compromise, CA, or CA expired | Stop the stack, delete all `pki-*` volumes, start again. The new CA gets a new `<env-id>`, and developers swap the trusted CA on their machines. |
| Revocation lists (CRL/OCSP) | **Not used.** Short leaf lifetimes plus re-issue/regeneration replace revocation in this local, single-owner environment. Documented as an accepted limitation. |
| Untrusted / wrong-host / expired certificate seen by a client | The handshake fails and the request fails. Services return `503 DEPENDENCY_UNAVAILABLE` with `retryable=true` in the §8.1 error envelope. A TLS failure is never treated as a game outcome. |
| Database certificate invalid | The service fails its readiness check and doesn't start serving. It never falls back to unencrypted JDBC. |

Regenerating the PKI doesn't touch application data volumes.

## 9. Responsibilities

| Who | Owns |
|---|---|
| ASAD | This design; `pki-init` image, script and volumes (DRAFT-48); Gateway and Keycloak TLS (DRAFT-30, DRAFT-48); hop inventory and its test plan (DRAFT-45); README trust steps (with DRAFT-39) |
| IHEB | Player server TLS, Player clients (H6, H9, H10) and Player Postgres (DRAFT-42); CI insecure-setting grep (DRAFT-37); shared `compose.yaml` edit coordination |
| YOUNES | Collection server TLS, its clients and Postgres (DRAFT-43) |
| KUMAR | Encounter server TLS, its clients (H6–H8) and Postgres (DRAFT-44) |

Edits to the shared `compose.yaml` follow the handover's proposed one-editor-per-change procedure.

## 10. Verification plan (DRAFT-30, DRAFT-42–45)

Run for **every hop H4–H11** with test-only certificates generated in the test run itself (never committed). Run H1–H3 for the Gateway listener.

| Case | Expected |
|---|---|
| Valid leaf from the stack CA, correct SAN | Handshake succeeds; request served |
| Leaf signed by a different (untrusted) CA | Handshake fails; client returns error / service `503 DEPENDENCY_UNAVAILABLE` |
| Expired leaf | Handshake fails |
| Not-yet-valid leaf | Handshake fails |
| Wrong SAN (e.g. Collection's cert presented by Encounter) | Hostname verification fails |
| Self-signed leaf not chained to the CA | Handshake fails |
| CA with name constraints issuing an out-of-scope name (e.g. `example.com`) | Rejected by the client |
| Plain HTTP to any service port | Connection refused / not served; no redirect that serves data |
| `sslmode=disable` or non-SSL connection to any Postgres | Rejected by `pg_hba` |
| TLS 1.0 / 1.1 client hello | Rejected |
| Container runtime check | `pki-init` and every consumer run non-root; a server can't read another server's key volume |
| Repository scan | No private keys or keystores tracked; no insecure-setting patterns (§6) |
| Leaf re-issue at under 30 days (simulated) | New leaf with new key; servers keep serving after reload or restart; clients unaffected |

## 11. Open questions and lab-specific unknowns

| # | Question | Owner | Blocks |
|---|---|---|---|
| Q1 | Does "each microservice uses self-signed certificates" (TR-15) literally require **each service's certificate to be self-signed**, rather than chained to a self-signed project CA? If so, the fallback is: `pki-init` issues self-signed leaves, and each client trusts the exact peer certificates it calls (a bundle of those leaves). This is more files and harder rotation, but the same verification rules. Please check the course Security lab copy. | All four | Final TR-15 compliance |
| Q2 | Does the Security lab require mutual TLS between services? This ADR uses server-auth TLS plus service JWTs (ADR-0001). | All four | DRAFT-45 |
| Q3 | Confirm the final Compose service names for Collection, Encounter, Keycloak and their databases, since they become SANs. | YOUNES, KUMAR, ASAD | DRAFT-43, 44, 48 |
| Q4 | Does CI need a TLS-enabled stack for its component tests (more setup), or only the unit-level certificate tests in §10? | IHEB | DRAFT-37 |
| Q5 | Is at-rest encryption (DRAFT-32) expected to reuse this PKI? This ADR covers data in transit only. | IHEB | DRAFT-32 |

## 12. Consequences

**Positive**

- `docker compose up` stays one command; certificates appear on first start.
- No key is ever in Git, and each checkout gets its own CA.
- One trust anchor for every client keeps configuration small, and the name-constrained CA limits the risk of trusting it on a laptop.
- The hop inventory gives DRAFT-45 a concrete, testable list.

**Negative / risks**

- Each developer must import the CA once per fresh PKI (a README step).
- No revocation infrastructure; we rely on short lifetimes and regeneration.
- Postgres key-permission handling needs a small start-command wrapper.
- The literal reading of TR-15 (Q1) could require the per-service self-signed fallback.

## 13. Approval

| Reviewer | Decision | Revision / date |
|---|---|---|
| ASAD | Author — PROPOSED | — |
| IHEB | AWAITING | — |
| YOUNES | AWAITING | — |
| KUMAR | AWAITING | — |
