# Named-team compatibility

This reconciliation uses the current Collection API. Gateway forwards `/api/v1/teams` and `/api/v1/teams/{teamId}` unchanged; it no longer rewrites a single-team alias to `/api/v1/team`. Internal Collection routes remain unavailable through Gateway.

The team screen lists saved teams, lets the player choose one or start a new draft, and submits a name plus ordered owned **monster IDs**. Species IDs are used only for catalogue labels. New teams use POST; existing teams use PUT with their exact team ID. Empty drafts cannot be submitted. Collection returns validity and validation codes and enforces ownership, names, team limits and write conflicts.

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

This local branch starts from starter browser demo #48 and additively merges main at `4f1018555a17777b38575ee144bddd5438273ba4`. Published #47/#48 histories are preserved. Player and Collection application code matches that main; their authorization and migration implementations were not changed. An independent frontend CI job checks generated types, type-checking, tests, lint and the build. The merge retains both Gateway and Encounter CI jobs and restricts host publication to Gateway's loopback HTTPS listener.

When #54/#55 land, merge updated main additively and preserve their security and integration assertions. Confirm the named-team gameplay model with the service owners before treating this browser reconciliation as gameplay approval. This change follows the actual API already on main.
