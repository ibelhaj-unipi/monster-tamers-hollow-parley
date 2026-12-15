# ADR-0002 — Certificate and trust design

| | |
|---|---|
| **Status** | PROPOSED, revision 4 — awaiting team approval (DRAFT-29). Compliance is claimed only once the §10 matrix passes for every client. |
| **Revision 2 (2026-11-10)** | After IHEB's review on PR #6: replaced the name-constrained project CA with **per-service self-signed certificates and exact per-host pinning** (§2, §4, §6). Recovery now removes a compromised certificate from every trust bundle, with a test that the old one is rejected (§8, §10). The default now matches the literal TR-15 wording. Narrowed the insecure-setting scan (§6.3) and stated the merge order with ADR-0001. |
| **Revision 3 (2026-11-10)** | After IHEB's re-review: the pinning wrapper checks the pinned certificate's validity dates itself, because a trust anchor's dates aren't checked by the JDK (§6.2). Rotation on an already-running stack restarts every affected client, with a test (§5, §8, §10). Recorded that PR #9's Collection receipt client must adopt the shared pinning setup (§9). |
| **Revision 4 (2026-12-02)** | Reconciled the design with merged main: the opt-in backend overlay already mounts Player and Collection server certificates and KeyStore-visible trust material, and Player has exact-certificate JVM clients. `pki-init` generation and Encounter/Gateway/Keycloak/Postgres roll-out remain future implementation. |
| **Owner** | ASAD (Workstream D — Gateway/Keycloak/Vue) |
| **Required reviewers** | IHEB (Compose/CI coordination, Player), YOUNES (Collection), KUMAR (Encounter) |
| **Requirements** | TR-15, TR-17; supports TR-01, TR-02, TR-05, TR-13, TR-14 |
| **Builds on** | [ADR-0001 identity and token policy](adr-0001-identity-and-token-policy.md) (PR #5, **merge #5 before this PR** so the link resolves); rulebook v1.0 §2 and §8.1 ("all TLS certificates are verified") |
| **Unblocks** | DRAFT-30 (Gateway HTTPS), DRAFT-42–44 (service and database TLS), DRAFT-45 (every inter-service hop), DRAFT-48 (Gateway and Keycloak in Compose), DRAFT-36 (Locust) |

> This ADR is a design only. It adds no certificates, keys, Compose services or code. The course Security lab specification isn't in this repository, so §11 lists what it might change.

## 1. Context

TR-15 requires that **all communication uses HTTPS/TLS** and that **each microservice uses self-signed certificates**. Rulebook §8.1 adds that every TLS certificate is verified: no `trust-all` setting and no disabled hostname checks.

Constraints from the rest of the project:

- `docker compose up` must start the whole backend from a clean checkout (TR-01). Certificates therefore can't be a manual pre-step.
- Private keys and secrets must never be committed (team handover; backlog DRAFT-29 acceptance criteria).
- Every container runs as non-root (TR-14). Player already runs as UID/GID `10001`, and Postgres as the image's `postgres` user.
- The Vue frontend runs outside Docker and calls `https://localhost:8443` (TR-05; ADR-0001 §4).
- The opt-in backend overlay now supplies server and outbound pinning configuration for Player and Collection. It is not yet complete for the final backend: Gateway, Keycloak, Encounter and PostgreSQL TLS configurations remain pending.

**Why revision 1's CA design was dropped.** IHEB's probes on PR #6 showed two problems with a shared project CA:

1. **Name Constraints aren't enforced everywhere.** Java 21's default `X509TrustManager`/PKIX validator accepted an `example.com` leaf issued by a root constrained to `localhost`, while OpenSSL rejected it. So a leaked CA key would not stay confined to our hostnames in the JVM clients, and importing that root host-wide is riskier than revision 1 claimed.
2. **Re-issuing a leaf doesn't revoke the old one.** With the CA unchanged and no CRL/OCSP, a stolen leaf and key stay valid until expiry.

The professor's wording also asks for self-signed certificates per microservice, which a CA-issued leaf is not. Revision 2 addresses all three by **removing the CA entirely**.

## 2. Decision summary

1. **Each TLS server has its own self-signed certificate** (TR-15, literal reading). There is no project CA, so there's no CA key to leak and no Name Constraints to rely on.
2. **Clients pin exact certificates per host.** Each client trusts **only** the certificates of the servers it actually calls (from the hop inventory, §3.2), and for each hostname it accepts **only the one certificate pinned for that hostname** (byte-for-byte match), in addition to normal validity and hostname checks. A key stolen from one server can't be used to impersonate any other server, even to a client that trusts both.
3. **Recovery removes the old certificate from every trust bundle.** Replacing a compromised certificate means generating a new key and certificate **and** rebuilding the clients' pin bundles without the old one. The old credential is then rejected everywhere, and that is tested (§8, §10).
4. **Nothing secret is committed.** A one-shot, non-root `pki-init` container generates keys at runtime into Docker volumes. Each server mounts only its own key.
5. **Every connection is verified.** There are no plain-HTTP listeners; Postgres uses `sslmode=verify-full`; there's no `trust-all`, `verify=False` or disabled hostname check.
6. **The browser gets scoped trust in the Gateway certificate only, never host-wide trust in a CA** (§7).
7. **Server-authenticated TLS only, no mutual TLS.** Caller identity between services comes from the client-credentials JWTs and binding checks in ADR-0001.

## 3. Endpoint and hop inventory

### 3.1 TLS servers (one self-signed certificate each)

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

The names follow the existing `player-*` pattern in `compose.yaml`. If a service is named differently when it's added, update this table, its SAN and the pin bundles in the same PR.

### 3.2 Hops and pin bundles

Every hop verifies validity, hostname **and** the exact pinned certificate for that host.

| # | Client → Server | Purpose | Client's pin bundle contains | Configured by |
|---|---|---|---|---|
| H1 | Browser (Vue) → `gateway` | All API calls and Keycloak login pages | `gateway` (scoped browser trust, §7) | Each developer |
| H2 | Locust (host) → `gateway` | Performance tests (TR-13) | `gateway` | ASAD (DRAFT-36) |
| H3 | Postman/Bruno (host) → `gateway` | Integration collections | `gateway` | Collection owners |
| H4 | `gateway` → `keycloak` | Proxy `/auth/**` | `keycloak` | ASAD |
| H5 | `gateway` → `player-service`, `collection-service`, `encounter-service` | Route `/api/v1/**` | those three | ASAD |
| H6 | `player-service`, `collection-service`, `encounter-service`, `gateway` → `keycloak` | JWKS fetch; client-credentials tokens | `keycloak` | Each service owner |
| H7 | `encounter-service` → `collection-service` | Snapshots, captures, receipts | `collection-service` | KUMAR |
| H8 | `encounter-service` → `player-service` | Snapshots, Standing, receipts | `player-service` | KUMAR |
| H9 | `player-service` → `collection-service` | Starter grant; capture-receipt verification | `collection-service` | IHEB |
| H10 | each service → its own Postgres | Persistence | only its own database | Each service owner |
| H11 | `keycloak` → `keycloak-postgres` | Keycloak persistence | `keycloak-postgres` | ASAD |
| H12 | `collection-service`, `player-service` → `encounter-service`; `collection-service` → `player-service` | ADR-0001 §5.1 binding lookups | the looked-up service | YOUNES, IHEB |

The resulting bundle per container is the union of its rows, for example Encounter = `keycloak`, `collection-service`, `player-service`, `encounter-postgres`. This table is the **hop inventory** DRAFT-45 tests against. A new hop isn't allowed in Compose until it's added here.

## 4. Certificate profile

Every server certificate is self-signed (issuer = subject, signed with its own key):

| Field | Value |
|---|---|
| Key | ECDSA P-256, a new key on every issue |
| Signature | ecdsa-with-SHA256 |
| Subject CN | `<compose service name> <env-id>` (`<env-id>` is a random per-environment suffix, so stale trust entries are easy to identify) |
| Validity | 90 days |
| Basic Constraints | `CA:FALSE` (critical) |
| Key Usage | `digitalSignature` (critical) |
| Extended Key Usage | `serverAuth` |
| Subject Alternative Name | Exactly the SANs in §3.1 |

**`CA:FALSE` is not relied on as a security boundary.** Some validators don't check basic constraints on a certificate that is itself a trust anchor. If they don't, a stolen key could sign another certificate that chains to it. The exact-match pinning in §6.2 is what stops that: a client accepts a host only when the presented end-entity certificate **is** the pinned one for that host, so any certificate signed by a stolen key is rejected. §10 tests this explicitly for every trust implementation we use.

If a future check shows a client in our stack rejecting ECDSA, use RSA-3072 for that certificate and record the exception here. Don't weaken verification.

## 5. Provisioning (`pki-init`)

A one-shot Compose service `pki-init`:

- Built from a small, digest-pinned image containing `openssl` and a script at `infrastructure/certificates/pki-init.sh` (added in DRAFT-48).
- Runs as non-root (`user: "10002:10002"`), `read_only: true`, `cap_drop: [ALL]` and `no-new-privileges`, matching Player's hardening.
- Is idempotent. On each start it:
  1. for each server in §3.1, generates a key and self-signed certificate if none exists, if the SANs differ from the inventory, if fewer than 30 days remain, or if a **revoke marker** is present (§8)
  2. rebuilds every client's pin bundle from the **current** certificates only, following §3.2. Retired certificates are never carried over.
  3. exports the public Gateway certificate for host tools (§7)
  4. exits 0

Every TLS server and client in Compose `depends_on: pki-init: condition: service_completed_successfully`, the same pattern the Player migrator already uses. That guarantees matching keys and pins **at container start only**.

**`depends_on` is not evidence that a running client picks up new pins.** On an already-running stack, a changed certificate or pin bundle takes effect only after the affected containers restart. So every rotation or revocation goes through one command, `infrastructure/certificates/rotate.sh [SERVER]` (added in DRAFT-48), which:

1. runs `pki-init` (with the revoke marker if a server is given)
2. reads which certificates and pin bundles changed
3. restarts every server whose key changed **and** every client whose pin bundle changed (`docker compose restart …`)
4. fails if any restarted container doesn't become healthy

Relying on SSL-bundle hot reload instead of restarts is allowed only for a client whose reload is covered by the §10 "running stack" test.

**Volume layout (one volume per consumer):**

| Volume | Contents | Mounted by |
|---|---|---|
| `pki-<server>` (one per §3.1 row) | `tls.crt`, `tls.key` (0440, group = server's GID) | `pki-init` (rw); that server only, read-only |
| `pki-pins-<client>` (one per client container) | `pins.json` (`hostname → certificate SHA-256`) and `trust.pem` (only that client's peer certificates) | `pki-init` (rw); that client only, read-only |
| `pki-host-export` | `gateway.crt` (public) | `pki-init` (rw); copied out by developers (§7) |

- **Group ownership:** `pki-init` writes each key with the consuming container's group ID and mode `0440`, and the consumer runs with that group. The non-root `pki-init` can do this without `chown` because its supplementary groups include each target GID (Compose `group_add`).
- **Postgres images:** Postgres refuses a key that isn't owned by its own user with mode `0600`. Its start command therefore copies `tls.key` from the read-only mount into its private `tmpfs`, `chmod 600`s it, then starts Postgres with `ssl=on` pointing at the copy. The details belong to DRAFT-42–44, but the key never leaves that container.

**Why runtime generation instead of committed test certificates:** committed keys would violate the no-keys-in-Git rule, and a key everyone shares is a key anyone can use against any developer who trusts it.

## 6. Server and client configuration rules

### 6.1 Servers

- **Spring services and the Gateway:** HTTPS only on 8443 via a Spring Boot PEM SSL bundle (`tls.crt` / `tls.key`), with **no HTTP connector**.
- **TLS versions:** TLS 1.3 and 1.2 only; TLS 1.0/1.1 and SSLv3 disabled. Use the JDK default cipher suites; don't hand-tune them.
- **Keycloak:** `KC_HTTPS_CERTIFICATE_FILE` / `KC_HTTPS_CERTIFICATE_KEY_FILE` from its volume, and `KC_HTTP_ENABLED=false`.
- **Postgres:** `ssl=on`, `ssl_min_protocol_version=TLSv1.2`. `pg_hba.conf` accepts only `hostssl` lines for remote connections, so plain `host` connections are rejected.

### 6.2 Clients (exact per-host pinning)

- **JVM services and the Gateway:** every outbound HTTP client uses one shared trust setup: Gateway routes, inter-service REST clients, ADR-0001 binding lookups and the JWT decoder's JWKS fetch. That setup:
  1. loads `trust.pem` (only this client's peer certificates) as the trust store, so the standard validity and hostname checks still run
  2. **additionally** requires the presented end-entity certificate's SHA-256 to equal `pins.json[hostname]` for the host being called, and rejects the connection otherwise. This is a small wrapper around the JDK's `X509ExtendedTrustManager`; it never replaces the standard checks.
  3. **additionally** checks the presented certificate's `notBefore`/`notAfter` against the current time itself (`X509Certificate.checkValidity()`). When a self-signed certificate is its own trust anchor, the JDK's PKIX validation doesn't check the anchor's validity dates, so without this an expired pinned certificate would still be accepted.
  3. keeps hostname verification on, with no custom permissive `HostnameVerifier` and no trust-all manager

  Each service owner adds this wrapper in DRAFT-42–44. I'll provide the reference version with the Gateway in DRAFT-30, so all four use the same code and tests.
- **JDBC (libpq/pgjdbc):** `sslmode=verify-full&sslrootcert=/pki-pins/<db>.crt`, where that file contains **only** that one database's certificate. A database client has exactly one peer, so the trust file is itself the pin. Never `require` or `prefer`, which encrypt without verifying the server.
- **Locust, Postman and Bruno:** trust **only** the exported `gateway.crt` (for example `REQUESTS_CA_BUNDLE=.local-pki/gateway.crt` for Python). `verify=False` and `-k` are not allowed in committed tests.
- **Fail closed:** a client that can't load its trust store or pin file must fail to start, never fall back to the JDK default store or plain HTTP.

### 6.3 Repository rules

- **CI scan (DRAFT-37), scoped to deployment configuration:** `compose.yaml`, `infrastructure/**`, `services/*/src/main/**`, `gateway/src/main/**` and `frontend/src/**` (excluding `*.spec.ts`) must not contain `trust-all`, `InsecureTrustManager`, `verify=False`, `--insecure`/`-k`, `sslmode=disable|allow|prefer|require`, or `http://` URLs for backend services.
- **Test code is excluded from that scan on purpose.** Negative-test fixtures need these settings (for example Player's controlled loopback HTTP JWKS fixture). Such fixtures should carry a comment naming the case they test.
- `.gitignore` excludes private key and keystore files (`*.key`, `*.p12`, `*.pfx`, `*.jks`) and the local export folder `/.local-pki/`.

## 7. Browser and host trust (H1–H3)

**Default: scoped, per-host trust, never a host-wide root.**

1. Use a **dedicated browser profile** for development.
2. Open `https://localhost:8443/` once in that profile and accept the certificate for that host after comparing its SHA-256 fingerprint with the one `pki-init` prints. The browser then trusts **that exact certificate for `localhost:8443` only**, in that profile only. The Vue app's API calls to the Gateway then work from `http://localhost:5173`.
3. When the Gateway certificate is replaced (§8), the browser warns again. Compare the new fingerprint printed by `pki-init` before accepting it.

**Host-wide import is not recommended** (for example `certutil -addstore Root`). A host-wide trust anchor is visible to every application on the machine, and as IHEB showed, not every validator honours certificate constraints on anchors. If the team later needs host-wide trust (say, a tool that can't use a per-host exception), it may only be recommended after the §10 "forged leaf signed by the Gateway key" case is tested and rejected for that specific browser or tool.

Host tools (Locust, Postman/Bruno) use the exported file directly (§6.2), with nothing added to OS trust:

```sh
docker compose cp pki-init:/pki-host-export/gateway.crt ./.local-pki/gateway.crt
```

The README gets the exact per-browser steps in DRAFT-39, after DRAFT-30 confirms them in Chrome, Edge and Firefox.

## 8. Expiry, rotation, compromise and invalid-certificate behaviour

| Event | Behaviour |
|---|---|
| Certificate has fewer than 30 days left | `pki-init` generates a new key and certificate on the next `docker compose up` and rebuilds all pin bundles. The old certificate is in no bundle afterwards. On a stack that is already running, use `rotate.sh` (§5), which also restarts the affected containers. |
| Certificate expired (stack left running past 90 days) | Clients reject the connection (fail closed). Recovery: `docker compose up` again, which re-runs `pki-init`. |
| **Suspected key compromise of one server** | Run `rotate.sh <server>` (§5), or with the stack stopped: 1) create a revoke marker (`docker compose run --rm pki-init revoke <server>`), 2) `docker compose up`. `pki-init` generates a new key and certificate and rebuilds **every** pin bundle **without** the old certificate, so every client rejects the old credential from the moment it restarts. For `gateway`, developers also remove the old per-host browser exception and accept the new fingerprint. |
| Revocation lists (CRL/OCSP) | Not used. Revocation is done by **removing the certificate from every pin bundle**, which is enforced by every client and tested in §10. Short lifetimes are a second line of defence, not the primary one. |
| Untrusted / wrong-host / unpinned / expired certificate seen by a client | The handshake fails and the request fails. Services return `503 DEPENDENCY_UNAVAILABLE` with `retryable=true` in the §8.1 error envelope. A TLS failure is never treated as a game outcome. |
| Database certificate invalid | The service fails its readiness check and doesn't start serving. It never falls back to unencrypted JDBC. |

Rotating certificates doesn't touch application data volumes.

## 9. Responsibilities

| Who | Owns |
|---|---|
| ASAD | This design; `pki-init` image, script, revoke command, `rotate.sh` and volumes (DRAFT-48); Gateway and Keycloak TLS (DRAFT-30, DRAFT-48); the reference pinning trust manager and its tests (DRAFT-30); hop inventory and its test plan (DRAFT-45); README trust steps (with DRAFT-39) |
| IHEB | Player server TLS, Player clients (H6, H9, H10, H12) and Player Postgres (DRAFT-42), including moving PR #9's `CollectionReceiptClient` (currently a default JDK `HttpClient`) onto the shared pinning setup; CI configuration scan (DRAFT-37); shared `compose.yaml` edit coordination |
| YOUNES | Collection server TLS, its clients (H6, H10, H12) and Postgres (DRAFT-43) |
| KUMAR | Encounter server TLS, its clients (H6–H8, H10) and Postgres (DRAFT-44) |

Edits to the shared `compose.yaml` follow the handover's proposed one-editor-per-change procedure.

## 10. Verification plan (DRAFT-30, DRAFT-42–45)

Run for **every hop H4–H12** with test-only keys and certificates generated in the test run itself (never committed). Run H1–H3 for the Gateway listener. Each case must pass for **every trust implementation we use**: JDK `X509TrustManager` plus our pinning wrapper, pgjdbc/libpq, Python `requests`/OpenSSL (Locust), the Postman/Bruno runner, and Chrome, Edge and Firefox for H1.

| Case | Expected |
|---|---|
| Correct pinned self-signed certificate, correct SAN | Handshake succeeds; request served |
| Self-signed certificate for the right host that isn't the pinned one | Rejected (pin mismatch) |
| **Leaf for host B signed with host A's key, where the client trusts A** | Rejected. This is the case that broke the CA design's name constraints; it must fail for every implementation listed above |
| Certificate pinned for a different host (e.g. Collection's certificate presented by Encounter) | Rejected (hostname and pin) |
| Expired certificate | Rejected |
| Not-yet-valid certificate | Rejected |
| **After compromise recovery (§8): old certificate and key presented again** | Rejected by every client that previously trusted it |
| After routine rotation: new certificate | Accepted; old certificate rejected |
| Plain HTTP to any service port | Connection refused / not served; no redirect that serves data |
| `sslmode=disable` or non-SSL connection to any Postgres | Rejected by `pg_hba` |
| TLS 1.0 / 1.1 client hello | Rejected |
| Container runtime check | `pki-init` and every consumer run non-root; a server can't read another server's key volume |
| Missing or unreadable pin file | Client fails to start |
| **Expired certificate that is itself the pinned trust anchor** | Rejected by the wrapper's own validity check, for every JVM client |
| **Running stack: rotate one server with `rotate.sh` while all containers are up** | Every client of that server restarts and connects with the new certificate; none keeps accepting the old one; nothing that didn't change is restarted |
| Running stack: certificate changed **without** `rotate.sh` (only `pki-init` re-run) | Documented as unsupported; the test confirms running clients still use the old pins, which is why `rotate.sh` is required |
| Repository scan (§6.3) | No private keys or keystores tracked; no insecure settings in deployment configuration |

## 11. Open questions and lab-specific unknowns

| # | Question | Owner | Blocks |
|---|---|---|---|
| ~~Q1~~ | **Resolved for repository design:** use per-service self-signed certificates, because this is the literal TR-15 interpretation and avoids a shared-CA compromise boundary. Final course-lab interpretation still requires confirmation by all four owners. | All four | Final TR-15 compliance |
| ~~Q2~~ | **Resolved:** use server-authenticated TLS only. Service caller identity is provided by ADR-0001 service JWTs, scopes and binding checks; mutual TLS is not required unless the course lab explicitly mandates it. | All four | DRAFT-45 |
| ~~Q3~~ | **Resolved for current names:** use `gateway`, `keycloak`, `player-service`, `collection-service`, `encounter-service`, `player-postgres`, `collection-postgres`, `encounter-postgres` and `keycloak-postgres`. Any rename requires a matching SAN and pin-bundle change in the same PR. | YOUNES, KUMAR, ASAD | DRAFT-43, 44, 48 |
| Q4 | CI should run certificate/pinning tests and a disposable TLS-enabled Compose stack, rather than certificate tests alone. | IHEB | DRAFT-37 |
| ~~Q5~~ | **Resolved as scope:** at-rest encryption is Issue #29 and is independent of in-transit certificate provisioning. | IHEB | DRAFT-32 |

## 12. Consequences

**Positive**

- Matches the literal TR-15 requirement.
- No CA key exists, so there is nothing whose leak would let someone mint certificates for other hosts.
- Compromise recovery is enforced by every client, not just by waiting for expiry.
- The browser trusts one certificate for one host in one profile, never a host-wide root.
- `docker compose up` stays one command, and the hop inventory gives DRAFT-45 a concrete, testable list.

**Negative / risks**

- More files than a single CA: one pin bundle per client container, rebuilt by `pki-init`.
- Every JVM client needs the small pinning wrapper. I'll provide one reference implementation and test suite to keep it consistent.
- Clients must restart after a rotation to pick up new pins. `rotate.sh` does that, so a plain `pki-init` re-run is not enough on a running stack.
- Developers accept the Gateway certificate again after each Gateway rotation, checking the fingerprint.
- Postgres key-permission handling needs a small start-command wrapper.

## 13. Approval

| Reviewer | Decision | Revision / date |
|---|---|---|
| ASAD | Author — PROPOSED | Revision 4, 2026-12-02 |
| IHEB | AWAITING (revision 1: changes requested) | — |
| YOUNES | AWAITING | — |
| KUMAR | AWAITING | — |
