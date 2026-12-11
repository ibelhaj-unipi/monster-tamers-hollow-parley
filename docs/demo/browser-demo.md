# Opt-in browser demo: signup through ordered team

This is a disposable local rehearsal for the integrated Gateway, Keycloak, Player, Collection and Vue slice. It exercises account creation, Charter selection, the fixed starter grant, collection reads and ordered team persistence. Encounter gameplay is not included.

## Prerequisites

- Complete the [local HTTPS setup](../../README.md#get-started), including trusting the printed Gateway certificate fingerprint. Keep browser certificate validation enabled.
- Start the default backend with `pwsh -File scripts/start-local-demo.ps1`, then start Vue with `cd frontend`, `npm ci` and `npm run dev -- --port 5174`.
- Run the following opt-in steps only after PR #48 and its Compose overlays are available in the checkout.

## Enable the disposable starter flow

From the repository root, create the local service accounts and short-lived credentials:

```powershell
python scripts/configure-local-starters.py
```

The script verifies the returned issuer, service-account subject, audience and scope, and fetches tokens through the Gateway using the local HTTPS certificate. It writes the token and local secret settings under `.local-demo/`; these files are ignored by Git. Run it again to refresh the Player token before another rehearsal.

Start the opt-in overlays:

```powershell
docker compose --project-name hollow-parley-demo --env-file .local-demo/demo.env --env-file .local-demo/demo.backend.env --env-file .local-demo/starter.env -f compose.yaml -f compose.backend.yaml -f compose.starter.yaml -f compose.starter-demo.yaml up --build --wait --wait-timeout 240
```

The `compose.starter-demo.yaml` overlay turns on Collection starter traffic and supplies the local service identity settings. The default backend Compose file keeps `COLLECTION_STARTER_ENABLED=false`.

## Rehearse the player journey

1. Open `http://localhost:5174` and create a fresh disposable account through Keycloak.
2. Select a Charter and wait for onboarding to show ready.
3. Confirm Mossgrum, Quillwick and Glimmoth are in the collection at Bond 1.
4. Save an ordered team with Quillwick first. Confirm it is valid, navigate away, return to the Team page and verify the saved order remains.

IHEB recorded a fresh-account rehearsal on 2026-12-04 using PR #48 at `0747e99` over PR #47 at `a0f13b3`: signup and login, Drover selection, all three starters, and a valid ordered team that remained saved after navigation. The hosted PR checks for both branches pass. This is recorded evidence; repeat the steps from the delivery checkout before presenting a new build.

## Stop the opt-in stack

From the repository root, stop the demo without deleting the Player and Collection database volumes:

```powershell
docker compose --project-name hollow-parley-demo --env-file .local-demo/demo.env --env-file .local-demo/demo.backend.env --env-file .local-demo/starter.env -f compose.yaml -f compose.backend.yaml -f compose.starter.yaml -f compose.starter-demo.yaml down
```

Do not add `--volumes` if you need to keep the local database state. Keep all generated credentials and tokens inside `.local-demo/`; never use these disposable credentials in a shared or production environment.
