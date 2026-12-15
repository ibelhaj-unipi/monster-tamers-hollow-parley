# Named-team compatibility

This reconciliation uses the current Collection API. Gateway forwards `/api/v1/teams` and `/api/v1/teams/{teamId}` unchanged; it no longer rewrites a single-team alias to `/api/v1/team`. Internal Collection routes remain unavailable through Gateway.

The team screen lists saved teams, lets the player choose one or start a new draft, and submits a name plus ordered owned **monster IDs**. Deleting a saved team requires confirmation; the UI removes it only after Collection succeeds with HTTP 204. A denied or failed deletion keeps the selected team visible. Species IDs are used only for catalogue labels. New teams use POST; existing teams use PUT with their exact team ID. Empty drafts cannot be submitted. Collection returns validity and validation codes and enforces ownership, names, team limits and write conflicts.

The screen keeps a rejected draft visible and offers a reload after a conflict. It does not automatically retry team creation after an uncertain network response. Collection responses do not support the previous `expectedTeamVersion`, `orderedSpeciesIds` or `speciesIds` write payloads. Team versions are returned by Collection; the UI does not invent an optimistic-lock field.

The external collection read keeps `/api/v1/collection/me`, which Gateway maps to Collection's `/api/v1/collection`. Its response contains owned monster IDs and embedded species; the client converts it to a display model while preserving the original monster IDs. The Gateway OpenAPI documents this wire response and the named-team routes. Encounter's proposed request schema now requires `teamId`; an Encounter screen is not implemented here.

## Verification

```sh
cd frontend
npm ci
npm run gen:api
npm run type-check
npm test
npm run lint
npm run build
cd ../gateway
sh ../mvnw -B clean verify
```

Frontend component tests use controlled Gateway responses. Gateway routing tests use signed JWTs and controlled upstreams; they do not prove a live Keycloak/HTTPS deployment. Rehearse a fresh account with real starter allocation, named-team creation and update after the combined branches are reviewed. Keep live Encounter settlement disabled until the production credential contract and full gameplay acceptance pass.

## Branch dependencies

This local branch starts from starter browser demo #48 and additively merges main through `69bdfd74f739d887371c641cabe6b74eacba8932`. Published #47/#48 histories are preserved. Player and Collection application code matches that main; their authorization and migration implementations were not changed. An independent frontend CI job checks generated types, type-checking, tests, lint and the build. The merge retains both Gateway and Encounter CI jobs and restricts host publication to Gateway's loopback HTTPS listener.

Main now records the [named-team agreement](../collection-service/named-team-review.md) and includes #54. Preserve its security and integration assertions when combining branches. #55 remains a separate integration-test PR; incorporate its independent contract job when it lands. Production player-bound credential issuance and final deployment verification remain open.

## Fresh-account browser rehearsal

Use the [opt-in starter demo](integration-plan.md#opt-in-browser-starter-demo), real Keycloak login and certificates trusted by the browser. Refresh the short-lived service credentials before starting. Keep the two users in separate browser contexts. Do not run Vite in mock mode.

1. Sign in as a fresh user A, choose a Charter, request starters and wait for `READY`. Check Mossgrum, Quillwick and Glimmoth at Bond 1.
2. Save two named teams with different leads. Select the second, reorder it and save. In Network, verify POST uses `name`/`monsterIds` and PUT targets the selected `teamId`. No species IDs, client-selected Bonds or legacy version fields belong in the write body.
3. Reload, select each saved team and verify its name, order and server validity. Team selection is local to this screen; Encounter admission must explicitly carry the chosen ID and version.
4. Cancel a deletion and verify no DELETE was sent. Confirm it, check HTTP 204 and verify that the other team remains after reloading. A failed deletion must leave the saved team visible.
5. Sign in as B and verify A's teams are absent. After B receives starters, B still has an independent empty team list. Check that internal paths remain unavailable through Gateway.

Record the tested commit and sanitized pass/fail results. The local component/routing results do not count as completion of this checklist. Production Encounter credential issuance and the final admission/settlement loop remain separate checks.

Gateway alone joins the `gateway-edge` network so Docker can publish its loopback HTTPS listener. The shared backend and service data networks remain internal. Keycloak, Player, Collection, migrators and databases do not join the edge network; their existing port restrictions and Gateway's internal-route denial remain enforced.
