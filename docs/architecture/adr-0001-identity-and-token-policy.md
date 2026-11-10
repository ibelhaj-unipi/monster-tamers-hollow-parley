# ADR-0001 — Identity provider and token policy

| | |
|---|---|
| **Status** | PROPOSED — awaiting team approval (DRAFT-22) |
| **Owner** | ASAD (Workstream D — Gateway/Keycloak/Vue) |
| **Required reviewers** | IHEB (Player identity mapping, integration), YOUNES and KUMAR (service-to-service authorization) |
| **Requirements** | RED US-01, US-02; YELLOW US-05; TR-05, TR-15, TR-17 |
| **Builds on** | Rulebook v1.0 §8.1 (common wire, identity and replay contract); Player Service security configuration at `main` `f1469a8` |
| **Unblocks** | DRAFT-23 (OAuth2 login/JWT), DRAFT-48 (Gateway + IdP in Compose), DRAFT-29 (certificate/trust), DRAFT-24 (Vue account shell) |

> This ADR records engineering choices only. It changes no gameplay rule, and it doesn't claim compliance with the course Access Security lab, whose specification isn't available in this repository (see §10).

## 1. Context

The professor's requirements (TR-17) call for OAuth2 authentication with JWT authorization, and for secure transmission, storage and validation of usernames and passwords. TR-05 says the Vue frontend runs outside Docker and calls the backend **only** through the localhost HTTPS Gateway. Rulebook §8.1 additionally requires:

- the canonical player identity comes from Player's issuer/subject mapping
- internal routes accept only narrowly scoped service JWTs for the recipient's audience
- ordinary user JWTs and unsigned player headers can never authorize cross-service effects

Current state (`main` `f1469a8`):

- Player Service is a stateless Spring resource server. It requires a nonblank `sub` and configures `issuer-uri`, `jwk-set-uri` and `audiences` from `PLAYER_OIDC_*` environment variables.
- Player provisions identity from **`(iss, sub)`** (`PlayerProfileService.provision(issuer, subject)`). The issuer string is therefore part of every player's identity key.
- No identity provider, Gateway or frontend exists yet. `.env.example` has placeholder OIDC values only.

## 2. Decision summary

1. **Identity provider: Keycloak**, one realm `hollow-parley`, run as a non-root container in the backend Compose stack, with the image version pinned by digest in DRAFT-48.
2. **Keycloak's public endpoints are served through the Gateway** under `/auth`. That keeps "frontend talks only to the Gateway" (TR-05) literally true, including the login redirect.
3. **Pinned public issuer:** `https://localhost:8443/auth/realms/hollow-parley`. It is a permanent identifier and must never change after the first player is provisioned.
4. **User tokens are relayed, not exchanged.** The Gateway validates the user access token and forwards it unchanged. Each service validates it again (issuer, signature, expiry, its own audience).
5. **Service-to-service calls use client-credentials tokens** issued to each calling service. Internal routes require the recipient's audience **and** a specific client role that no user token can carry.
6. **Vue is a public OIDC client** using Authorization Code + PKCE (S256), with tokens held in memory only.
7. **Passwords never reach our services.** Registration (US-01) and login (US-02) happen on Keycloak's own pages over HTTPS. Keycloak stores and verifies credentials.

## 3. Identity provider

**Chosen:** Keycloak, a self-hosted OIDC/OAuth2 server.

| Option | Why not chosen |
|---|---|
| Hand-written auth service | Re-implements password storage, brute-force protection and key rotation; highest security risk and effort |
| External SaaS IdP (Auth0, etc.) | Breaks "`docker compose up` starts the entire backend" (TR-01) and needs external accounts |
| Spring Authorization Server | Viable, but needs our own user registration UI and credential storage code |

Keycloak gives us self-registration, password hashing, a password policy, brute-force detection, signing-key rotation and a JWKS endpoint without custom code.

**Realm configuration is code.** A realm import JSON is committed at `infrastructure/keycloak/realm-hollow-parley.json`:

- It holds no secrets. Client secrets and the admin bootstrap password are `${env.…}` placeholders filled from `.env`, which is never committed.
- `.env.example` documents every variable with placeholder values.

## 4. Network placement and issuer

```
Browser (Vue, outside Docker)
   │  HTTPS only, single origin https://localhost:8443
   ▼
Gateway ──/api/v1/**──► Player / Collection / Encounter   (HTTPS, verified certs)
   │
   └──/auth/**───────► Keycloak                            (HTTPS, verified certs)

Services ──JWKS (backchannel)──► https://keycloak:8443/auth/realms/hollow-parley/protocol/openid-connect/certs
```

- Keycloak runs with relative path `/auth` (`KC_HTTP_RELATIVE_PATH=/auth`). Its public hostname is pinned to `https://localhost:8443/auth` (`KC_HOSTNAME`), and the Gateway forwards `X-Forwarded-*` headers.
- Backchannel requests from services use the internal Docker hostname (`KC_HOSTNAME_BACKCHANNEL_DYNAMIC=true`). Keycloak's port is **not** published to the host.
- The Gateway does **not** apply JWT authentication to `/auth/**`. It forwards only Keycloak's public realm endpoints (`/auth/realms/hollow-parley/**`, `/auth/resources/**`) and **blocks the admin console and admin API** (`/auth/admin/**`).

**Issuer vs. key location (the "two hostnames" problem).** Tokens carry the browser-facing issuer, but containers can't resolve `localhost:8443` to the Gateway. Every resource server is therefore configured with:

| Property | Value | Purpose |
|---|---|---|
| `issuer-uri` | `https://localhost:8443/auth/realms/hollow-parley` | Exact `iss` string match only |
| `jwk-set-uri` | `https://keycloak:8443/auth/realms/hollow-parley/protocol/openid-connect/certs` | Where signing keys are fetched |
| `audiences` | the service's own audience (§5) | `aud` check |

When `jwk-set-uri` is set, Spring Boot builds the decoder from it and validates `iss` against `issuer-uri` without OIDC discovery. Player already exposes exactly these three settings (`PLAYER_OIDC_ISSUER`, `PLAYER_OIDC_JWK_SET_URI`, `PLAYER_OIDC_AUDIENCE`), so **Player needs configuration values only, not code changes**.

**Issuer permanence:** because Player keys identity on `(iss, sub)`, changing the issuer string (host, port, path or realm name) would orphan every existing player. Any change needs a documented migration approved by IHEB.

**Fallback (if routing Keycloak through the Gateway proves impractical in DRAFT-48):**

- Publish Keycloak directly on `https://localhost:8444` and record this as an explicit, justified TR-05 exception: the browser visits the IdP for login only, and never for game data.
- The issuer becomes `https://localhost:8444/realms/hollow-parley`. This fallback must be decided **before** any player is provisioned in a shared environment.

## 5. Clients, audiences and roles

| Keycloak client | Type | Grant | Used by | Access-token `aud` |
|---|---|---|---|---|
| `hollow-parley-web` | public | Authorization Code + PKCE S256 | Vue | `hollow-parley-gateway`, `player-service`, `collection-service`, `encounter-service` (audience mappers) |
| `player-service` | confidential | client credentials | Player → Collection | `collection-service` |
| `encounter-service` | confidential | client credentials | Encounter → Collection, Player | `collection-service`, `player-service` |
| `collection-service` | confidential | — (resource only, unless a later contract needs outbound calls) | — | — |
| `hollow-parley-gateway` | bearer-only (audience) | — | — | — |

**Internal roles.** These are client roles on the *recipient*, granted only to the *caller's* service account. They map one-to-one to the internal operations in rulebook §8.3.

| Recipient | Role | Granted to | Internal operation |
|---|---|---|---|
| collection-service | `starter-grant:write` | `player-service` | `PUT /internal/v1/players/{playerId}/starter-grant` |
| collection-service | `team-snapshot:create` | `encounter-service` | `POST /internal/v1/team-snapshots` |
| collection-service | `capture:write` | `encounter-service` | `PUT /internal/v1/encounter-captures/{encounterId}` |
| collection-service | `capture-receipt:read` | `encounter-service`, `player-service` | `GET /internal/v1/encounter-captures/{encounterId}` |
| player-service | `player-snapshot:create` | `encounter-service` | `POST /internal/v1/player-snapshots` |
| player-service | `standing:write` | `encounter-service` | `PUT /internal/v1/encounter-standing/{encounterId}` |
| player-service | `standing-receipt:read` | `encounter-service` | `GET /internal/v1/encounter-standing/{encounterId}` |

**Authorization rules every service enforces:**

- **`/api/v1/**`:** valid user token with the service's audience. The player is derived from `(iss, sub)` through Player's mapping, never from a body, path or header. A request for another player's resource gets the uniform public `404 RESOURCE_NOT_FOUND`.
- **`/internal/v1/**`:** valid token with the service's audience **and** the exact role listed above in `resource_access.<recipient>.roles`. User tokens never carry these roles, so a user token gets `403`, even though user tokens also list the service audiences.
- **Unsigned headers** (`X-Player-Id`, etc.) are never trusted for identity.

**Why relay instead of token exchange.** Multi-audience user tokens mean a user token accepted by one service is accepted by the others for **that same user's** public routes. This is the same authority the Gateway already grants that user, and internal effects stay protected by role checks. Token exchange (narrowing `aud` per hop) adds Keycloak configuration and a network round-trip per request for little gain at this scale. We can revisit it if the course's security lab requires per-hop audience narrowing.

**Gateway responsibilities:**

- Validate the user token on `/api/v1/**` (issuer, signature, expiry, `aud` contains `hollow-parley-gateway`) and reject early with `401` in the §8.1 error envelope.
- Forward `Authorization` unchanged.
- Never forward `/internal/**` from outside (see DRAFT-21).
- Strip any client-supplied identity headers.

The Gateway is not an authorization authority for game rules. Services still validate every token themselves (defence in depth).

## 6. Token and session policy

| Setting | Value | Reason |
|---|---|---|
| Signing algorithm | RS256 (realm RSA key) | Standard JWKS validation; no shared secret in services |
| Access token lifetime | 5 min | Bounds the damage from a leaked token; services don't check revocation |
| Service (client-credentials) token lifetime | 5 min; callers cache and refresh before expiry | Same |
| SSO session idle / max | 30 min / 10 h | Usable play session without permanent login |
| Refresh tokens | Enabled for `hollow-parley-web`, **rotation on**, reuse = 0 (a reused refresh token revokes the session) | Detects stolen refresh tokens |
| Clock skew tolerance | 30 s at Gateway and services | Container clock drift |
| Required claims | `iss` (exact), `sub` (nonblank), `aud`, `exp`, `iat`; `nbf` honoured if present | Matches DRAFT-23 negative-token matrix |
| `alg=none` / HS* tokens | Rejected | Only RS256 keys from JWKS are trusted |

**Key rotation:**

- Add a new active realm key and keep the previous one *passive*, still published in JWKS, for at least the longest token lifetime (10 h session ceiling).
- Then disable the old key.
- Services cache JWKS and refetch it when they see an unknown `kid`, which Spring's Nimbus decoder does by default. Rotation therefore needs no service restart.

**Logout:** Vue calls the Keycloak end-session endpoint and drops its in-memory tokens. Already-issued access tokens stay valid until they expire (≤ 5 min). This is acceptable because they carry no long-term authority.

## 7. Vue (browser) policy

- Library: a standard OIDC client (`oidc-client-ts` or `keycloak-js`), chosen in DRAFT-24. **No hand-rolled OAuth.**
- Authorization Code + PKCE S256 only; implicit and password grants are disabled on the client.
- Keycloak client settings:
  - redirect URIs and web origins are exact values for the Vue dev origin (`http://localhost:5173` by default, documented in the README)
  - no wildcards
- Tokens are stored **in memory only**, never in `localStorage` or `sessionStorage`. After a page reload, Vue performs a silent re-login (`prompt=none`) against the Keycloak SSO cookie, which lives on the Gateway origin.
- The browser makes no authorization decisions. The UI may hide buttons, but every rule is enforced server-side.
- Registration (US-01) uses Keycloak's registration page. After the first login, Vue calls `POST /api/v1/players/me` to provision the Player profile, as the existing contract already defines.

## 8. Passwords and account data (TR-17, US-05)

- Our code never receives, logs or stores user passwords. Only Keycloak's login and registration pages handle them, over HTTPS (DRAFT-30 / DRAFT-29).
- Realm password policy: minimum length 12; not equal to the username; recent-password history 3. Hashing uses Keycloak's default algorithm and iterations, not reduced.
- Brute-force detection: on, with temporary lockout after repeated failures.
- Email verification and SMTP: **off** for local Compose, since no mail server is available. This is a deliberate local-environment limitation, documented in the README.
- Keycloak data uses its own PostgreSQL database and credentials, separate from service databases (service-owned persistence).
- Tokens, client secrets and passwords must never appear in logs, persisted history, test artifacts or committed files (rulebook §8.1).

## 9. Configuration contract (to add to `.env.example` in DRAFT-23/48)

```
# Keycloak
KC_BOOTSTRAP_ADMIN_USERNAME=replace_with_local_admin
KC_BOOTSTRAP_ADMIN_PASSWORD=replace_with_local_admin_password
KEYCLOAK_DB_USER=replace_with_local_keycloak_db_user
KEYCLOAK_DB_PASSWORD=replace_with_local_keycloak_db_password

# Shared public issuer (identical for every resource server)
OIDC_ISSUER=https://localhost:8443/auth/realms/hollow-parley
OIDC_JWK_SET_URI=https://keycloak:8443/auth/realms/hollow-parley/protocol/openid-connect/certs

# Per-service audiences / client secrets
PLAYER_OIDC_AUDIENCE=player-service
PLAYER_SERVICE_CLIENT_SECRET=replace_with_local_secret
ENCOUNTER_SERVICE_CLIENT_SECRET=replace_with_local_secret
```

`PLAYER_OIDC_ISSUER` and `PLAYER_OIDC_JWK_SET_URI` keep their current names and take the shared values.

## 10. Open questions and lab-specific unknowns

| # | Question | Owner | Blocks |
|---|---|---|---|
| Q1 | Does the course Access Security lab mandate a specific IdP, flow or password-handling scheme that differs from this ADR? The lab specification isn't in the repository. | All four, using course copies | Final TR-17 compliance |
| Q2 | Is routing Keycloak through the Gateway (`/auth`) acceptable, or does the team prefer the §4 fallback? Must be settled before any shared environment provisions players. | ASAD + IHEB | DRAFT-48 |
| Q3 | Does Collection need outbound service calls (e.g. to Player)? If so, add a client and roles. | YOUNES | DRAFT-49 |
| Q4 | Final Vue dev origin and port (`http://localhost:5173`?). It is needed for exact redirect URIs and CORS. | ASAD | DRAFT-24 |
| Q5 | Should US-05 include an account deletion or export path? It isn't in the RED/YELLOW scope as paraphrased; confirm against the Project backlog. | IHEB | DRAFT-07 |

## 11. Consequences

**Positive**

- No credential code in our services. Player works with configuration only.
- A single origin for the browser satisfies TR-05, and CORS is limited to the Vue origin.
- Internal effect routes can't be called with a user token, which satisfies rulebook §8.1.

**Negative / risks**

- The Gateway must proxy Keycloak correctly (forwarded headers, path prefix). This is verified in DRAFT-48.
- Multi-audience user tokens are broader than strictly needed. This is mitigated by role-gated internal routes and short lifetimes.
- The issuer is permanent. Changing the host or port later needs a Player identity migration.
- Keycloak adds a container and a database to Compose, with startup ordering via health checks (DRAFT-48).

## 12. Verification plan (executed in DRAFT-23 / DRAFT-48)

Use a test-only issuer and JWKS in CI, with no real credentials.

| Case | Expected |
|---|---|
| Valid user token, own resource | 200 |
| Missing / malformed `Authorization` | 401, §8.1 envelope |
| Expired, or `nbf` in the future beyond skew | 401 |
| Wrong `iss` (e.g. internal hostname issuer) | 401 |
| Wrong `aud` (no service audience) | 401 |
| Bad signature / unknown `kid` after refetch / `alg=none` / HS256 | 401 |
| Blank `sub` | 401 (already enforced by Player) |
| User token on `/internal/v1/**` | 403 |
| Service token with audience but wrong role | 403 |
| Service token with correct audience and role | 2xx |
| Another player's resource via `/api/v1/**` | 404 `RESOURCE_NOT_FOUND` |
| External request to `/internal/**` or `/auth/admin/**` via Gateway | 404 at Gateway, never forwarded |
| Spoofed `X-Player-Id` header | Ignored; identity from token only |
| Key rotation (new active key, old passive) | Old and new tokens both accepted until old key disabled |
| Log scan after test run | No token, secret or password values present |

## 13. Approval

| Reviewer | Decision | Revision / date |
|---|---|---|
| ASAD | Author — PROPOSED | — |
| IHEB | AWAITING | — |
| YOUNES | AWAITING | — |
| KUMAR | AWAITING | — |
