# Design decisions and assumptions

Collection owns the catalogue, ownership records, named teams and reward receipts. Player owns accounts, Charters and Standing. Encounter resolves gameplay. Each service writes its own database. Collection accepts service commands over HTTPS and records the result locally, so a failed acknowledgement can be retried without repeating its effect.

## Preparation and play

**Named teams.** A player may have zero to five saved teams. Each has a name unique for that player ignoring case and one to three distinct owned monsters. The first member is Lead. Teams can share a monster. These are the approved v1.0 defaults. There is no global active team. Encounter selects an explicit team and version, so changing one saved team cannot silently change another selection.

**Ownership and Bond.** A species ID identifies a catalogue definition. A monster ID identifies one player's entry, unique per player and species. Force, Cunning and Empathy describe the species. Bond represents progression for that owner. Under the [game rules](../gameplay/hollow-parley-rules-v1-proposed.md), Encounter adds `floor((Bond - 1) / 2)` to each axis after Lead weighting. Collection supplies the frozen inputs and maintains Bond.

**Settlement.** An Accord or Flawless Accord creates an entry at Bond 1 or adds one to the current Bond, capped at 5. A duplicate at 4 reaches 5 without an extra reward. A duplicate already at 5 generates an entitlement for 5 Standing, verified and applied by Player. Truce and Rebuff still consume a sequence number with no capture. Settlement uses the serialized ownership state at commit time, so an older snapshot cannot overwrite newer progress.

## Retry rules

| Operation | Durable identity and behavior |
| --- | --- |
| Starters | After Player records the Charter and onboarding request, Collection verifies that source and commits Mossgrum, Quillwick and Glimmoth at Bond 1 with one permanent receipt per player. Matching grant, rules and policy replay before another source lookup. Conflicting inputs return 409. |
| Admission | The encounter ID binds player, team, expected version and rules. The first accepted request freezes ordered members, stats, Bonds, versions and the applied result sequence. Exact replay survives team edits and deletion. The current snapshot GET is a preview. |
| Capture | An encounter ID binds the full command. A per-player sequence starts at 1. Commit the ownership change, receipt and outbox row together. After a lost response, retry unchanged. For `SEQUENCE_GAP` settle earlier results first. Investigate `KEY_CONFLICT` or `RULESET_MISMATCH` before proceeding. |
| Legacy grant | A separate player-scoped idempotency key binds one species. Keep the grant scope unassigned in the ordered encounter flow. |

## Security and client assumptions

The browser must call only Gateway over HTTPS. Collection validates the JWT. For personal collection and team routes it also resolves the caller through Player's read-only state endpoint. Foreign resource lookups return 404. Submitting another player's monster in a roster returns 403. The service denies unlisted routes. Internal operations require a configured caller identity, both audiences and the specific scope. Encounter must bind the player in a signed `player_id`. Only the dedicated Player verifier may read a capture receipt without that claim.

The client follows catalogue cursors, fetches authenticated images separately, renders names as text and preserves roster order. It sends owned monster IDs and the chosen team ID, converting the team version to decimal text for admission. On a stale selection it refreshes and asks for a new selection. The server validates ownership and rules. The browser never supplies an authoritative player identity, Bond, encounter result or reward. After onboarding, display the collection once Player confirms the receipt.

See the [service README](../../services/collection-service/README.md) for deployment assumptions and the [review](final-review.md) for unresolved transport, storage and live identity checks.
