# ADR-0001 — Identity provider and token policy

| | |
|---|---|
| **Status** | PROPOSED, revision 6 — awaiting team approval (DRAFT-22) |
| **Revision 2 (2026-11-10)** | After IHEB's review on PR #5: added actor/result binding for internal operations (§5.1), separated today's Player validation from this policy (§4, §6.1), and specified trusted proxy-header handling (§4.1) |
| **Revision 3 (2026-11-10)** | After IHEB's re-review: aligned internal auth with PR #9 (separate internal audiences, `scope`-claim operation scopes, `azp` + `sub` caller check, HTTPS) so one Keycloak realm serves both (§5). Exact replay runs before any dependency call (§5.1). Standing binds through the Collection receipt only, as in PR #9. Raised the signed `player_id` claim as Q7 (§5.2). |
| **Revision 4 (2026-12-02)** | Proposed dropping the signed `player_id` claim in favor of authenticated source-of-truth lookups (§5.1–§5.2). Superseded by revision 5 after review against Player's current settlement contract. |
| **Revision 5 (2026-12-03)** | Reconciled the Player settlement policy with current `main`: preserve the signed `player_id` requirement on Player Standing settlement/read routes; reopen Q7 for an agreed way to issue and validate player-bound service tokens (§5.2). Updated Player timestamp-validation facts and remaining work (§1, §6.1). |
| **Revision 6 (2026-12-15)** | Documented the signed player binding for snapshots and Standing, separated the proposed admission lookup from current behavior and added verification cases. Q7 remains open pending the #58 proof of concept. |
| **Owner** | ASAD (Workstream D — Gateway/Keycloak/Vue) |
| **Required reviewers** | IHEB (Player identity mapping, integration), YOUNES and KUMAR (service-to-service authorization) |
| **Requirements** | RED US-01, US-02; YELLOW US-05; TR-05, TR-15, TR-17 |
| **Builds on** | Rulebook v1.0 §8.1 (common wire, identity and replay contract); current Player identity, timestamp-validation and snapshot and Standing-settlement contracts on `main` |
| **Unblocks** | DRAFT-23 (OAuth2 login/JWT), DRAFT-48 (Gateway + IdP in Compose), DRAFT-29 (certificate/trust), DRAFT-24 (Vue account shell) |

> This ADR records engineering choices only. It changes no gameplay rule, and it doesn't claim compliance with the course Access Security lab, whose specification isn't available in this repository (see §10).

## 1. Context

The professor's requirements (TR-17) call for OAuth2 authentication with JWT authorization, and for secure transmission, storage and validation of usernames and passwords. TR-05 says the Vue frontend runs outside Docker and calls the backend **only** through the localhost HTTPS Gateway. Rulebook §8.1 additionally requires:

- the canonical player identity comes from Player's issuer/subject mapping
- internal routes accept only narrowly scoped service JWTs for the recipient's audience
- ordinary user JWTs and unsigned player headers can never authorize cross-service effects

Current state (`main`):

- Player Service is a stateless Spring resource server. It requires a nonblank `sub` and configures `issuer-uri`, `jwk-set-uri` and `audiences` from `PLAYER_OIDC_*` environment variables.
- Player requires signed `exp` and `iat`, requires `exp` to follow `iat`, and applies a 30-second tolerance to `exp`, `iat` and optional `nbf` through `RequiredJwtTimestampValidator`. The remaining Gateway and provider checks are tracked in §6.1.
- Player's internal snapshot, Standing settlement and receipt-read routes require HTTPS, the Encounter caller (`azp` and service-account `sub`), both Player public and internal audiences, the route's `scope`, and a signed `player_id` claim that matches the command or receipt owner. A regular service-account token without a player-bound claim cannot call these routes successfully.
- Player provisions identity from **`(iss, sub)`** (`PlayerProfileService.provision(issuer, subject)`). The issuer string is therefore part of every player's identity key.
- No identity provider, Gateway or frontend exists yet. `.env.example` has placeholder OIDC values only.

## 2. Decision summary

1. **Identity provider: Keycloak**, one realm `hollow-parley`, run as a non-root container in the backend Compose stack, with the image version pinned by digest in DRAFT-48.
2. **Keycloak's public endpoints are served through the Gateway** under `/auth`. That keeps "frontend talks only to the Gateway" (TR-05) literally true, including the login redirect.
3. **Pinned public issuer:** `https://localhost:8443/auth/realms/hollow-parley`. It is a permanent identifier and must never change after the first player is provisioned.
4. **User tokens are relayed, not exchanged.** The Gateway validates the user access token and forwards it unchanged. Each service validates it again (issuer, signature, expiry, its own audience).
5. **Service-to-service calls use client-credentials tokens** issued to each calling service. Internal routes require the recipient's internal audience, the expected caller (`azp` + `sub`) **and** an operation scope, none of which a user token can carry.
6. **Player-bound operations require signed identity.** Player checks the signed `player_id` for snapshot creation, Standing settlement and receipt reads (§5.2). Settlement also verifies the Collection receipt.
7. **Vue is a public OIDC client** using Authorization Code + PKCE (S256), with tokens held in memory only.
8. **Passwords never reach our services.** Registration (US-01) and login (US-02) happen on Keycloak's own pages over HTTPS. Keycloak stores and verifies credentials.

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

- Keycloak runs with relative path `/auth` (`KC_HTTP_RELATIVE_PATH=/auth`). Its public hostname is pinned to `https://localhost:8443/auth` (`KC_HOSTNAME`). Proxy headers are handled as in §4.1; the Gateway never passes client-supplied values through.
- Backchannel requests from services use the internal Docker hostname (`KC_HOSTNAME_BACKCHANNEL_DYNAMIC=true`). Keycloak's port is **not** published to the host.
- The Gateway does **not** apply JWT authentication to `/auth/**`. It forwards only Keycloak's public realm endpoints (`/auth/realms/hollow-parley/**`, `/auth/resources/**`) and **blocks the admin console and admin API** (`/auth/admin/**`).

**Issuer vs. key location (the "two hostnames" problem).** Tokens carry the browser-facing issuer, but containers can't resolve `localhost:8443` to the Gateway. Every resource server is therefore configured with:

| Property | Value | Purpose |
|---|---|---|
| `issuer-uri` | `https://localhost:8443/auth/realms/hollow-parley` | Exact `iss` string match only |
| `jwk-set-uri` | `https://keycloak:8443/auth/realms/hollow-parley/protocol/openid-connect/certs` | Where signing keys are fetched |
| `audiences` | the service's own audience (§5) | `aud` check |

When `jwk-set-uri` is set, Spring Boot builds the decoder from it and validates `iss` against `issuer-uri` without OIDC discovery. Player already exposes exactly these three settings (`PLAYER_OIDC_ISSUER`, `PLAYER_OIDC_JWK_SET_URI`, `PLAYER_OIDC_AUDIENCE`), so **the issuer, key-location and audience wiring needs configuration values only**. Player now enforces required `exp`/`iat` and timestamp skew. The remaining public-client `azp`, Gateway and provider integration work is listed in §6.1.

### 4.1 Proxy headers (Gateway → Keycloak)

Keycloak trusts proxy headers to work out the client's address, scheme and host, and uses them in brute-force detection and redirect decisions. A client must never be able to set them.

- **The Gateway removes every inbound `Forwarded`, `X-Forwarded-For`, `X-Forwarded-Host`, `X-Forwarded-Proto`, `X-Forwarded-Port` and `X-Real-IP` header** from browser requests, then sets `X-Forwarded-*` itself from the actual connection (client IP, `https`, `localhost:8443`). It never appends to a client-supplied chain.
- **Keycloak** runs with `KC_PROXY_HEADERS=xforwarded` (matching what the Gateway sets) and `KC_PROXY_TRUSTED_ADDRESSES` limited to the Gateway's address on the internal network. Headers from any other source are ignored.
- **Services** don't use forwarded headers for any decision. Identity comes only from tokens.
- This follows Keycloak's reverse-proxy guidance (https://www.keycloak.org/server/reverseproxy), which requires the proxy to set and overwrite these headers. A forged-header test is in §12.

**Issuer permanence:** because Player keys identity on `(iss, sub)`, changing the issuer string (host, port, path or realm name) would orphan every existing player. Any change needs a documented migration approved by IHEB.

**Fallback (if routing Keycloak through the Gateway proves impractical in DRAFT-48):**

- Publish Keycloak directly on `https://localhost:8444` and record this as an explicit, justified TR-05 exception: the browser visits the IdP for login only, and never for game data.
- The issuer becomes `https://localhost:8444/realms/hollow-parley`. This fallback must be decided **before** any player is provisioned in a shared environment.

## 5. Clients, audiences and scopes

Revision 3 adopts the internal-auth conventions already implemented and tested in Player's settlement code (PR #9), so one Keycloak realm works for every service: **a separate internal audience per service, operation scopes in the `scope` claim, and a caller check on both `azp` and `sub`.**

**Audiences.** Each service has two audiences:

| Service | Public audience | Internal audience |
|---|---|---|
| Player | `player-service` | `player-service-internal` |
| Collection | `collection-service` | `collection-service-internal` |
| Encounter | `encounter-service` | `encounter-service-internal` |

The two audiences of a service must differ (PR #9 refuses to start internal routes otherwise). The exact strings are deployment configuration; these are the proposed defaults.

| Keycloak client | Type | Grant | Used by | Access-token `aud` |
|---|---|---|---|---|
| `hollow-parley-web` | public | Authorization Code + PKCE S256 | Vue | `hollow-parley-gateway` and the three **public** audiences. Never an internal audience. |
| `encounter-service` | confidential | client credentials | Encounter → Collection, Player | each target's public **and** internal audience (Player's validator requires both, as in PR #9) |
| `player-service` | confidential | client credentials | Player → Collection | `collection-service`, `collection-service-internal` |
| `collection-service` | confidential | client credentials | Collection → Encounter, Player (binding lookups, §5.1) | public + internal audiences of Encounter and Player |
| `hollow-parley-gateway` | bearer-only (audience) | — | — | — |

**Operation scopes.** These are Keycloak client scopes assigned only to the caller's client, delivered in the space-separated `scope` claim, and named `<recipient>:<resource>:read|write` following PR #9's `player:standing:*`.

| Recipient | Scope | Granted to | Internal operation |
|---|---|---|---|
| Player | `player:standing:write` | `encounter-service` | `PUT /internal/v1/encounter-standing/{encounterId}` (**implemented in PR #9**) |
| Player | `player:standing:read` | `encounter-service` | `GET /internal/v1/encounter-standing/{encounterId}` (**implemented in PR #9**) |
| Player | `player:snapshot:write` | `encounter-service` | `POST /internal/v1/player-snapshots` (implemented in PR #50, see §5.2) |
| Player | `player:onboarding:read` | `collection-service` | `GET /internal/v1/players/{playerId}/onboarding` (**new**, §5.1) |
| Collection | `collection:starter-grant:write` | `player-service` | `PUT /internal/v1/players/{playerId}/starter-grant` |
| Collection | `collection:team-snapshot:write` | `encounter-service` | `POST /internal/v1/team-snapshots` |
| Collection | `collection:capture:write` | `encounter-service` | `PUT /internal/v1/encounter-captures/{encounterId}` |
| Collection | `collection:capture:read` | `encounter-service`, `player-service` | `GET /internal/v1/encounter-captures/{encounterId}` |
| Encounter | `encounter:admission:read` | `collection-service`, `player-service` | `GET /internal/v1/admissions/{encounterId}` (**new**, §5.1) |
| Encounter | `encounter:result:read` | `collection-service` | `GET /internal/v1/results/{encounterId}` (**new**, §5.1) |

The **new** read-only routes are proposals that the owning service has to accept (§10, Q3 and Q6).

**Authorization rules every service enforces:**

- **`/api/v1/**`:** a valid **user** token with the service's public audience and `azp = hollow-parley-web`. Rejected if the token carries the service's **internal** audience or a configured service caller's `azp`/`sub` (as PR #9's `publicApi` check does). The player is derived from `(iss, sub)` through Player's mapping, never from a body, path or header. A request for another player's resource gets the uniform public `404 RESOURCE_NOT_FOUND`.
- **`/internal/v1/**`:** HTTPS only, plus a valid **service** token that has:
  - the service's public **and** internal audience
  - `azp` equal to the configured calling client **and** `sub` equal to that client's configured service-account subject
  - the exact operation scope listed above

  User tokens never carry an internal audience, so they're rejected.
- **Effect routes also pass the binding check in §5.1.** Caller identity alone is not enough.
- **Unsigned headers** (`X-Player-Id`, etc.) are never trusted for identity.

### 5.1 Actor and result binding for internal operations

A service token shows **which service** is calling and **which operation** it may call. It doesn't show that the `playerId`, `encounterId` or result in the request body really belong together. Rulebook §8.1 requires protected actor context, and §7 requires each effect to be bound to the exact player, result and receipt.

**Chosen: authenticated lookup at the source of truth.** Before applying any internal effect, the recipient re-reads the authoritative record from the service that owns it and checks that the request matches it field by field. Request bodies are treated as claims to verify, never as facts.

- The lookup goes to the **configured origin** of the owning service, never to a URL from the request, using the recipient's own service token and a `*:read` scope from the table above.
- This is the same pattern rulebook §7.2 step 5 already uses for Player verifying the Collection receipt, and that PR #9 implements. It only extends it to every effect.

**Proposed order of checks.** The additional Player snapshot admission lookup requires agreement from Player and Encounter owners. It is absent from the current snapshot flow.

1. Authenticate and authorize the caller (§5).
2. Validate the request shape.
3. **Look up a durable receipt for this exact semantic command, and replay it if one exists.** No dependency is called for an exact replay, so a retry after a lost acknowledgement still works while the owning service is down.
4. Only for a fresh command: run the binding lookup below.
5. Apply the effect under the normal sequence and locking rules.

| Internal effect | Caller | Recipient looks up | Must match |
|---|---|---|---|
| `PUT …/starter-grant` | Player | Player `GET /internal/v1/players/{playerId}/onboarding` | `playerId`, `grantId`, `rulesVersion`, `starterPolicyDigest`; onboarding requested and Charter chosen |
| `POST /internal/v1/team-snapshots` | Encounter | Encounter `GET /internal/v1/admissions/{encounterId}` | `playerId`, `encounterId`, `expectedTeamVersion`, `rulesVersion`; admission still pending |
| `POST /internal/v1/player-snapshots` | Encounter | **Future proposal only** — Encounter `GET /internal/v1/admissions/{encounterId}` | `playerId`, `encounterId`, `tier`, `rulesVersion`; admission still pending |
| `PUT …/encounter-captures/{encounterId}` | Encounter | Encounter `GET /internal/v1/results/{encounterId}` | `playerId`, `encounterId`, `resultSeq`, `resultDigest`, `rulesVersion`, `policyDigest`, `outcome`, `tier`, `speciesId` |
| `PUT …/encounter-standing/{encounterId}` | Encounter | Collection `GET …/encounter-captures/{encounterId}` only (**as implemented in PR #9**) | `collectionReceiptId`, `collectionReceiptDigest`, `playerId`, `encounterId`, `resultSeq`, `resultDigest`, `rulesVersion`, `policyDigest`, `outcome`, `tier`, `speciesId` (rulebook §7.2 step 5) |

**Why Standing doesn't also read Encounter's result.** The Collection receipt already carries every result field. Collection only issues it after its own lookup has checked those fields against Encounter's result (the capture row above). So the receipt is a verified copy of the result, and a second Encounter lookup from Player would add a dependency without adding protection. PR #9 does exactly this.

**Outcomes of the check** (to agree with the owners; all use the §8.1 error envelope and apply no effect):

| Situation | Response |
|---|---|
| Referenced admission/result/onboarding doesn't exist | `403 FORBIDDEN`, not retryable |
| Exists but a field differs from the request | `409 KEY_CONFLICT`, not retryable |
| Owning service unreachable or times out | `503 DEPENDENCY_UNAVAILABLE`, retryable |
| Matches | Continue to apply the effect under the normal sequence rules |

**Read routes** (`GET …-receipt`, `GET …/admissions`, `GET …/results`) return only the one record named in the path to a caller holding the matching `*:read` scope, and never list records.

### 5.2 Player-bound service tokens

**Current Player contract:** Player's internal `PUT /internal/v1/encounter-standing/{encounterId}` and `GET /internal/v1/encounter-standing/{encounterId}` routes require a signed `player_id` claim. For settlement, Player requires that claim to be a UUID matching the command's `playerId`; receipt reads return only a receipt owned by the claimed player. The claim supplements (and never replaces) issuer, signature, audiences, `azp`, service-account `sub`, operation scope, HTTPS, exact-replay handling and Collection receipt verification. Missing or malformed `player_id` returns 403. A claim that disagrees with a valid settlement command also returns 403. On a receipt read, a valid player identity that does not own the receipt receives 404.

**Player snapshots (PR #50).** On `POST /internal/v1/player-snapshots`, Player requires HTTPS, a valid signed JWT with the configured issuer, valid timestamps, both Player public and internal audiences, the Encounter client (`azp`) and service-account `sub`, and `player:snapshot:write`. The signed `player_id` must be a UUID matching the request body’s `playerId`, including on replay. A missing, malformed or mismatched claim returns 403. Player currently performs no Encounter admission lookup.

This ADR retains that contract. It does not authorize removing or weakening the claim. Player/onboarding and other routes that do not require a player-bound service actor must not infer one from a client-supplied body or unsigned `X-Player-Id` header.

**Q7 remains open.** A static client mapper cannot supply a different signed `player_id` for each player. I propose testing the Keycloak extension described in [PR #58](https://github.com/ibelhaj-unipi/monster-tamers-hollow-parley/pull/58) for Player snapshots, Standing settlement and receipt reads. Keep the configured Encounter service identity, both Player audiences and the scope for the specific operation. The current Player checks bind the token to a player. They do not limit it to a single encounter.

**Proposed recovery rules.** At admission, the issuer verifies user identity and obtains the canonical player UUID from Player. Encounter saves the reservation and idempotency key before requesting delegation. If the response is lost, the same authenticated client may recover the existing matching delegation. Without a recorded grant, a logged-out player must repeat admission. Identity stores the delegation with a fixed expiry. Encounter stores the handle with the operation, never the browser token. Logout permits renewal only for admitted work. Completion, revocation or expiry stops renewal. Previously issued tokens may remain valid until expiry.

ASAD, IHEB and KUMAR still need to agree on the binding proof, maximum retry window and revocation rules. Keep settlement disabled until the real-provider checks in §12 pass.

Unsigned `X-Player-Id`, `X-Encounter-Id` or similar headers are never trusted. Request IDs remain claims to verify against the authoritative records in §5.1.

**Alternatives considered:**

- **Forwarding the user's token as actor proof.** Rejected: settlement runs after the result commits and can retry long after the 5-minute user token has expired (rulebook §7.2).
- **Encounter-signed actor assertions (JWS).** Possible, but it adds a second signing key to manage and rotate. Recipients would still have to trust Encounter's assertion, which is no stronger than reading Encounter's record directly. We can revisit it if lookup latency becomes a problem.

**Why relay instead of token exchange.** Multi-audience user tokens mean a user token accepted by one service is accepted by the others for **that same user's** public routes. This is the same authority the Gateway already grants that user, and internal effects stay protected by internal audiences, caller checks and scopes. Token exchange (narrowing `aud` per hop) adds Keycloak configuration and a network round-trip per request for little gain at this scale. We can revisit it if the course's security lab requires per-hop audience narrowing.

**Gateway responsibilities:**

- Validate the user token on `/api/v1/**` (issuer, signature, `exp`/`iat` with skew, `aud` contains `hollow-parley-gateway`, `azp = hollow-parley-web`) and reject early with `401` in the §8.1 error envelope.
- Forward `Authorization` unchanged.
- Never forward `/internal/**` from outside (see DRAFT-21).
- Strip any client-supplied identity headers, and handle proxy headers as in §4.1.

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
| Required claims | `iss` (exact), `sub` (nonblank), `aud`, `azp`, `exp`, `iat`; `nbf` honoured if present. A token **missing** `exp` or `iat` is rejected, not treated as non-expiring | Matches DRAFT-23 negative-token matrix |
| `alg=none` / HS* tokens | Rejected | Only RS256 keys from JWKS are trusted |

### 6.1 What Player enforces today vs. this policy

Player `main` now installs `RequiredJwtTimestampValidator`: `exp` and `iat` are mandatory, `exp` must follow `iat`, expiration and future issuance accept at most 30 seconds of skew, and optional `nbf` accepts at most 30 seconds of future skew. The validator has boundary tests. Player's snapshot and Standing routes also enforce HTTPS, the configured Encounter `azp` and service-account `sub`, both the public and internal Player audiences, route-specific scopes, and the signed `player_id` ownership check. These are implemented Player-side controls; they do not verify a live Keycloak deployment or the Gateway.

| Work | Owner | Task |
|---|---|---|
| Require the approved public client `azp` at the Gateway and confirm the Player public-route policy matches it without weakening route-specific authorization | ASAD + IHEB | DRAFT-23 |
| Test Gateway/public-client wrong `azp`, wrong issuer/audience, missing timestamps, and rejection of service tokens on public routes | ASAD + IHEB | DRAFT-23 |
| Apply and test the same timestamp and public/internal token separation rules in Collection and Encounter | YOUNES, KUMAR | DRAFT-23 (shared checklist) |
| Validate the proposed issuer, JWKS, audiences, caller identities and player-bound claim against a real disposable Keycloak realm; resolve Q7 before snapshot and Standing integration | ASAD + IHEB + KUMAR | DRAFT-23, DRAFT-48, PR #9 |

This documentation PR changes no runtime code. The rows above are the implementation plan.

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
| Q3 | §5.1 gives Collection outbound calls (binding lookups to Encounter and Player), so it now has a client. **YOUNES:** OK with doing these lookups before each effect? **IHEB:** OK with adding `GET /internal/v1/players/{playerId}/onboarding`? | YOUNES, IHEB | DRAFT-49, DRAFT-33 |
| Q6 | **KUMAR:** OK with Encounter exposing read-only `GET /internal/v1/admissions/{encounterId}` and `GET /internal/v1/results/{encounterId}` for the §5.1 binding checks? | KUMAR | DRAFT-50 |
| Q7 | Can the #58 proposal issue player-bound credentials for snapshots, Standing writes and receipt reads while preserving the configured Encounter identity through recovery? Agree on delegation lifetime and verify with two players before acceptance. | ASAD, IHEB, KUMAR | #18, #50, #58, DRAFT-23, DRAFT-48 |
| Q8 | Final audience strings (`*-internal` proposed) and each service-account `sub`, which Keycloak generates per environment and must be passed to services as configuration (PR #9's `encounterSubject`). | IHEB, ASAD | DRAFT-48 |
| Q4 | Final Vue dev origin and port (`http://localhost:5173`?). It is needed for exact redirect URIs and CORS. | ASAD | DRAFT-24 |
| Q5 | Should US-05 include an account deletion or export path? It isn't in the RED/YELLOW scope as paraphrased; confirm against the Project backlog. | IHEB | DRAFT-07 |

## 11. Consequences

**Positive**

- No password or login code in our services. Player's required-timestamp checks are implemented; Gateway/public-client `azp` enforcement, real provider integration and the player-bound token issuance mechanism remain open (§6.1, Q7).
- A single origin for the browser satisfies TR-05, and CORS is limited to the Vue origin.
- Internal effect routes can't be called with a user token, and every effect is bound to its real player and result (§5.1), which satisfies rulebook §7 and §8.1.

**Negative / risks**

- The Gateway must proxy Keycloak correctly (forwarded headers, path prefix). This is verified in DRAFT-48.
- Multi-audience user tokens are broader than strictly needed. This is mitigated by separate internal audiences, scope-gated internal routes and short lifetimes.
- The issuer is permanent. Changing the host or port later needs a Player identity migration.
- Keycloak adds a container and a database to Compose, with startup ordering via health checks (DRAFT-48).
- The §5.1 lookups add one internal round-trip per effect, plus three small read-only routes for their owners to build. Settlement is already asynchronous, so the latency doesn't block gameplay.

## 12. Verification plan for DRAFT-23 and DRAFT-48

Use a test-only issuer and JWKS in CI, with no real credentials.

| Case | Expected |
|---|---|
| Valid user token, own resource | 200 |
| Missing / malformed `Authorization` | 401, §8.1 envelope |
| Expired by 31 s, or `nbf` in the future beyond skew | 401 |
| Expired by 29 s (inside the 30 s skew) | 200 |
| Token with no `exp` claim | 401 |
| Token with no `iat` claim | 401 |
| `iat` in the future beyond skew | 401 |
| Service (client-credentials) token on a public `/api/v1/**` route | 401 (`azp` is not `hollow-parley-web`) |
| User token with wrong `azp` | 401 |
| Wrong `iss` (e.g. internal hostname issuer) | 401 |
| Wrong `aud` (no service audience) | 401 |
| Bad signature / unknown `kid` after refetch / `alg=none` / HS256 | 401 |
| Blank `sub` | 401 (already enforced by Player) |
| User token on `/internal/v1/**` | 403 |
| Service token with both audiences but the wrong scope | 403 |
| Service token with only the public audience (no internal audience) | 403 |
| Token with the right `azp` but a different `sub` | 403 |
| Internal route over plain HTTP | Rejected (HTTPS required) |
| Service token with both audiences, right caller, scope and any required signed player binding, and a request matching the source record | 2xx |
| Player snapshot with valid Encounter credentials, matching signed player, valid body and fresh idempotency key for an eligible player | 201 on creation, 200 with the original snapshot on exact replay |
| Player snapshot with missing, malformed or mismatched signed `player_id`, including on replay | 403, no snapshot created or returned |
| Standing PUT with a missing, malformed or mismatched signed `player_id` on a valid command, including replay | 403, no Standing change or receipt returned |
| Standing GET with a missing or malformed signed `player_id` | 403, no receipt returned |
| Standing GET with a valid signed `player_id` belonging to another player | 404, no receipt disclosed |
| Q7 proof with two concurrent players on real Keycloak, including lost delegation response, logout and restart between capture and Standing | Recover only the existing matching grant, reject swapped handles and verify a single effect per operation. Expired or revoked grants cannot renew. |
| Exact replay of an already-settled command while the dependency (e.g. Collection) is down | Original receipt returned; no dependency call |
| Service token from the wrong calling client (`azp`), even with the scope | 403 |
| User token carrying an internal audience on a public route (misconfigured realm) | 401 |
| Internal effect with no actor context (missing `playerId` or `encounterId`) | 400 |
| Internal effect with an implemented source lookup for an admission/result that doesn't exist (forged actor) | 403, no effect applied |
| Authorized request with a valid player binding but a conflicting field in an authoritative source record under the proposed §5.1 lookup | 409 `KEY_CONFLICT`, no effect applied. A failed signed-player check returns 403 before this comparison. |
| Binding lookup target unreachable | 503 `DEPENDENCY_UNAVAILABLE`, retryable, no effect applied |
| Another player's resource via `/api/v1/**` | 404 `RESOURCE_NOT_FOUND` |
| External request to `/internal/**` or `/auth/admin/**` via Gateway | 404 at Gateway, never forwarded |
| Spoofed `X-Player-Id` header | Ignored; identity from token only |
| Browser sends forged `Forwarded` / `X-Forwarded-For` / `X-Forwarded-Host` / `X-Forwarded-Proto` | Gateway drops them and sets its own; Keycloak sees the real client address, so repeated failed logins from a forged address still trigger lockout |
| Request reaches Keycloak with `X-Forwarded-*` from an address that isn't the Gateway | Headers ignored (`KC_PROXY_TRUSTED_ADDRESSES`) |
| Key rotation (new active key, old passive) | Old and new tokens both accepted until old key disabled |
| Log scan after test run | No token, secret or password values present |

## 13. Approval

| Reviewer | Decision | Revision / date |
|---|---|---|
| ASAD | Author — PROPOSED | Revision 6, 2026-12-15 |
| IHEB | AWAITING | — |
| YOUNES | AWAITING | — |
| KUMAR | AWAITING | — |
