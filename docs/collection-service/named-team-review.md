# Named teams and Encounter admission

**Approved on 2026-12-13, as confirmed by Younes.** The team agreed to support up to five named teams per player, select one explicitly for each encounter and retire the single-team Gateway mapping. The agreement covers the client contracts and player-bound service credentials below. Final deployment verification remains open.

This decision covers the [gameplay change](../gameplay/hollow-parley-rules-v1-proposed.md#4-saved-teams-traits-and-exact-calculation-order) introduced in `3cb1978` and the Collection API reviewed at `0582f19`. The original v1.0 approval and its policy digest remain unchanged.

## Agreed client contract

* **Preparation.** A player can have no saved teams. Each saved team requires a name and one to three distinct owned monsters. The first is Lead. Teams may share a monster. Names are unique per player ignoring case. Duplicate names and a sixth team return 409.
* **Gateway and Vue.** Use `GET /api/v1/teams` for the caller's `items` and `POST /api/v1/teams` with `name` and ordered `monsterIds` to create a team. Use `GET`, `PUT` or `DELETE` on `/api/v1/teams/{teamId}` for that team. An existing player with no teams gets 200 and an empty list. A missing Player profile gets 404 `RESOURCE_NOT_FOUND` and remains unprovisioned. Forward a browser token accepted by both services. Keep internal paths private.
* **Encounter.** Each admission selects a `teamId`. Convert the numeric `teamVersion` from Collection to decimal text for `expectedTeamVersion`. Send it with the sighting ID and version, team ID and rules version. An edit changes the version. Refresh stale selections before a new admission. Preserve the encounter ID and original inputs on retries so the frozen order and Bonds survive later edits. Submit every committed result in player sequence order, including outcomes without a capture.
* **Integration.** Check [the Collection contract](../openapi/collection-service.yaml) and [internal caller requirements](../../services/collection-service/README.md#internal-encounter-api). The Encounter service token must bind the acting player in a signed `player_id` claim. Never let the browser supply the authenticated player's identity.

## Compatibility check before combining branches

In the locally available Gateway/Vue revision `b848ddd`, `frontend/src/api/collection.ts` reads and replaces a single team via `/api/v1/teams/me`. The Gateway maps that path to `/api/v1/team`, which Collection denies. Confirm that the final Gateway, Vue client and generated types support listing, creating, editing, deleting and explicitly selecting teams. Changing the rewrite alone would leave the single-team request and response shapes in place.

## Local results on 2026-12-13

The [two opt-in checks](../../tests/integration/collection-gameplay/README.md) used service sources at `0582f195204fbd96b3ba2bdf4a21d38337ad48e3`, runner `e33ff1cac0e6ae7bce5bd7f7ecf0e8dab3ec2dfa`, PostgreSQL 16.10 and disposable HTTPS identities. These are local results. The combined deployment still needs verification.

| Check | Result | Collection JAR SHA-256 |
| --- | --- | --- |
| Preserved starter contract | 13 passed, 0 skipped. Includes failed-insert rollback, simultaneous grants, conflicting retries, lost acknowledgement, database restart and TLS rejection. | `6cabc24d4be0b37bbfd35248e19eefa254f516ede1fea97b3bb073aa6d2fd29e` |
| Two-player gameplay | 1 passed, 0 skipped. Both players received all three starters at Bond 1. The selected second team survived replay with its original order and Bonds. A fresh snapshot showed the reordered team, Bond 2 and sequence 1. The peer's collection and both starter receipts were unchanged. | `0ba87399168cc428a7f84748de25d5f3cdae60f676e7f7c633677f83e8f788cd` |

## Final stack acceptance

Record the combined commit, deployed image digests, identity configuration version and sanitized results. Keep credentials and raw tokens out of the report.

1. Provision two users through the final identity and Gateway flow. Choose a Charter for each. Request starters for A and verify B remains empty. Wait for A's verified `READY` receipt. Check exactly one Mossgrum, Quillwick and Glimmoth at Bond 1. Repeat for B.
2. Save two teams for A with different leads. Select the second one in Vue. Check its ID, ordering and version in Encounter's persisted snapshot. Verify B cannot read A's team or monsters. Check that the real issuer supplies player-bound credentials for each caller.
3. Settle an encounter, retry the same result after a lost acknowledgement and restart Collection. Verify the original snapshot, one capture effect, unchanged receipts and no changes for B. Replay A's starter request and check that updated Bonds survive. Verify a conflicting grant fails without writes.
4. Run the [isolated provider checks](../../tests/integration/collection-gameplay/README.md) against the same source revision for fault injection and concurrency. Keep destructive fault injection confined to disposable databases.
