# Hollow Parley frontend (Vue)

The player-facing web app. It runs **outside Docker** and talks to the backend **only through the HTTPS Gateway** (`https://localhost:8444`), as TR-05 requires. It contains no game rules: the server decides everything, and the app only displays it.

**Status:** core player-facing vertical slice: sign-in, profile/state, Charter choice, starter onboarding, owned collection and saved-team editor. The UI follows the Gateway contract and does not implement gameplay rules. The contract currently marks onboarding and Collection endpoints as not implemented upstream, and Player state as partial; until those fields/routes are served, the app shows pending or API error states instead of inventing data.

## Requirements

- Node.js 20.19 or newer (tested with Node 24)

## Run it

```sh
cd frontend
npm ci
```

**Against the mock Gateway (no backend needed):**

```sh
npm run dev:mock
```

Open http://localhost:5174. A "Mock API" badge shows in the header. Sign-in is simulated, and the Player routes are answered in the browser following `docs/api/gateway.openapi.yaml`. The mock still uses a placeholder rules version for onboarding and does not mock Collection routes; these fixtures are not authoritative and nothing leaves your machine.

> **The mock is provisional.** Its onboarding behaviour (pending, then ready after two polls) and the `v1.0` rules version are placeholders. The real app never falls back to this version: onboarding is sent only when Player supplies `rulesVersion`. Tests against the mock check UI behavior, not the starter-receipt flow. Real Keycloak login and registration, and browser certificate trust, still need integration tests against the real stack.

**Against the local Gateway and Keycloak:**

```sh
cd ..
pwsh -File scripts/start-local-demo.ps1
cd frontend
npm run dev -- --port 5174
```

Before signing in, trust the Gateway certificate printed by the startup script. The local settings use `https://localhost:8444` and the `hollow-parley` realm. The starter-grant client remains disabled in the default local stack, so new accounts have no starter creatures yet.

## Checks

```sh
npm run type-check
npm run lint
npm test
npm run build
```

CI runs the same checks (`.github/workflows/frontend.yml`) and also fails if `src/api/schema.d.ts` no longer matches the Gateway spec. After changing `docs/api/gateway.openapi.yaml`, run `npm run gen:api` and commit the result.

`npm run build` produces `dist/` for the real Gateway. The mock Gateway and its service worker are left out of it; they're only built with `--mode mock`.

## How it's put together

| Path | What |
|---|---|
| `src/api/client.ts` | The only code that calls the backend. It refuses anything that isn't a plain `https://<gateway>/api/v1/...` path (no `..`/`.` segments, encoded dots or slashes, or backslashes, checked both before and after URL normalization), sends the bearer token and `Idempotency-Key`, sends no cookies, and turns the shared error format into `ApiError`. |
| `src/api/schema.d.ts` | Types generated from the Gateway spec. Run `npm run gen:api` after the spec changes. |
| `src/api/player.ts` | Player operations from the spec. |
| `src/api/collection.ts` | Paginated species/collection reads and versioned team reads/writes from the spec. |
| `src/auth/oidcAuth.ts` | Keycloak sign-in: Authorization Code + PKCE, tokens in memory only, silent sign-in after reload (ADR-0001 §7). |
| `src/auth/auth.ts` | The auth interface and the mock sign-in used by `dev:mock` and tests. |
| `src/mocks/` | The mock Gateway (MSW), used by `dev:mock` and the tests. |
| `src/content/display.ts` | Display text only (Charter names, Rank names). It never decides a rule. |
| `src/composables/` | Account loading and onboarding polling. |
| `src/views/`, `src/components/` | Screens and shared UI. |

## Rules this code follows

- **Gateway only.** No request goes anywhere except the Gateway's `/api/v1/` routes. `src/gateway-only.spec.ts` checks every request the core slice makes.
- **Big numbers stay strings.** Standing and `resultSeq` come as decimal strings and are shown as-is, never passed through JavaScript `Number`.
- **One `Idempotency-Key` per user action**, reused when retrying that same action, so a retry never repeats an effect.
- **Technical errors are not game results.** A failed or unreachable server shows an error with its reference ID, and a retry button when the server says the error is retryable.
- **Tokens never touch storage.** Only the short-lived login handshake state uses `sessionStorage`, because it has to survive the redirect to Keycloak.
