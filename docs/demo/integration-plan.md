# Minimum playable demo integration plan

## Configuration and boundaries

1. Start from [the verified Compose foundation](../../compose.backend.yaml). Player and Collection use separate PostgreSQL databases, private DB networks and one-shot migration jobs. Reuse the same pattern for Encounter and Keycloak once their images and configuration are reviewed. Keep the database ports private, use isolated runtime and migration roles, and gate applications on successful migrations. Database TLS remains follow-up deployment work under [#28](https://github.com/ibelhaj-unipi/monster-tamers-hollow-parley/issues/28).
2. Asad provides the test Keycloak realm, registration/login policy and browser OIDC client. Use authorization code with PKCE and exact callback and logout origins. Align issuer, JWKS, audiences, client identities and scopes across Gateway and services. Store secrets and leaf keys outside Git. Publish only the approved TLS browser entry points for Gateway and identity.
3. Configure Vue in live mode with the Gateway HTTPS origin and OIDC issuer. The browser calls public Gateway routes. Gateway validates the caller, applies a public route allowlist, removes untrusted forwarding identity headers, and verifies upstream TLS. Internal service endpoints stay on backend networks. Owners must reconcile #7's proposed collection/team routes and onboarding response schema with service-owned APIs before regenerating Vue types. [Gateway contract review](https://github.com/ibelhaj-unipi/monster-tamers-hollow-parley/pull/7) · [Gateway/Keycloak #19](https://github.com/ibelhaj-unipi/monster-tamers-hollow-parley/issues/19)
4. Use the exact expected leaf, hostname and validity checks on required HTTPS hops. Asad and Younes still need to agree on Collection pins for each Player, token and JWKS origin. Missing required pins should fail startup. Invalid TLS must fail before an outbound HTTP credential or grant can be sent or applied. Coordinate server and pin replacement, restart or recreate affected clients and verify the retired leaf is rejected. Apply [the starter overlay](../../compose.starter.yaml) only after the corrected provider passes the 13-case gate. Rotate tokens through the read-only directory mount using atomic replacement. [TLS proposal #6](https://github.com/ibelhaj-unipi/monster-tamers-hollow-parley/pull/6) · [#28](https://github.com/ibelhaj-unipi/monster-tamers-hollow-parley/issues/28)

## Request flow and failure behavior

1. The player registers and signs in through Keycloak. Vue calls Gateway to provision the Player profile and read state. Player binds the accepted issuer and subject to its canonical UUID. Login failure leaves the session unauthenticated. A provisioning retry uses the same identity and retains the same profile.
2. Vue sends the Charter choice and requests the fixed starter set. Player commits the intent and returns `202 PENDING`. The Player worker sends the stable grant intent over pinned HTTPS with the scoped service token. Collection reads Player's authoritative onboarding source before applying a fresh grant. Missing source returns 403, conflicting source returns 409, and source unavailability or a TLS failure returns retryable 503. Collection commits the three Bond 1 rows and receipt atomically. Player verifies the receipt before changing state to `READY`. An exact replay returns the existing receipt, including during a source outage.
3. Vue reads the owned collection and submits an ordered team with its expected version. Collection validates ownership, order, uniqueness and size. A stale edit requires a refresh. An empty draft can be saved under the rulebook, and it cannot enter an encounter.
4. Encounter owns the sighting, admission, frozen snapshots and result. It obtains authorized Player and Collection snapshots and persists the server draws before resolution. A failure to load a dependency leaves a recoverable technical state and never becomes a gameplay outcome. Use the reviewed Encounter API once Kumar publishes it. [Rules §§4–6](../gameplay/hollow-parley-rules-v1-proposed.md)
5. Encounter delivers the durable result to Collection first. Collection applies capture/Bond and records its immutable result receipt. Encounter then sends the bound Standing intent to Player. Player verifies the canonical Collection receipt and atomically applies the next sequence with its Standing receipt. Each owner replays its own saved effect once. The UI shows a committed outcome and pending settlement separately until both effects reconcile. [Rules §7](../gameplay/hollow-parley-rules-v1-proposed.md)

## Shortest delivery order

Before promoting a demo build, require a successful dependency scan in addition to the runtime image gates. The audited main run failed during Trivy installation. Recheck the pinned installer on the same baseline and fix its installation path if the failure repeats.

| Owner | First priority | Then |
| --- | --- | --- |
| Iheb | Add an authenticated Player runtime smoke on the existing disposable Compose harness. | Run all 13 provider cases against Younes's corrected exact SHA. Publish the acceptance evidence before enabling starter traffic. Coordinate snapshot and Standing fixtures after owner review. |
| Younes | Fix #34's missing-source status and outbound TLS, with actual provider tests. | Verify ownership/team APIs, agree on a canonical snapshot contract with Kumar, then implement ordered capture/Bond receipts under #23. |
| Kumar | Publish #25's Encounter foundation and agree on snapshot and result contracts. | Deliver one real tier-1 sighting, deterministic resolution and durable delivery path, preserving outcome and retry rules. |
| Asad | Resolve #18 and #28 with the service owners, then implement Keycloak and TLS Gateway under #19. | Sync the Gateway schema, regenerate Vue types, and connect the existing account flow before adding team, encounter and result screens. |

### Ranked independent Iheb work

| Order | Task | Impact | Dependencies, complexity and risk |
| --- | --- | --- | --- |
| 1 | Add authenticated Player runtime smoke | Gives the demo a tested opening sequence and validates Player across container restart. | No pending teammate contract. Small test-only addition. Low risk with a disposable fixture and no internal route exposure. |
| 2 | Make exact-provider acceptance evidence easy to reproduce | Shortens the time from a corrected #34 SHA to activation. | Existing local harness is available. Publication and passing release evidence depend on provider fixes. Moderate CI risk if provider inputs are implicit. |
| 3 | Verify Player replay while a receipt dependency is unavailable | Improves demo recovery confidence for Standing. | Can run with a controlled upstream. Real settlement needs Collection and Encounter receipts. Avoid a second redundant fixture if existing checks already cover the case. |
| 4 | Wire Encounter snapshots and Standing delivery | Unlocks the final playable loop. | Wait for Kumar and Younes to agree on contracts, identity and versions. Highest coupling and security risk. |

**First coding task:** Extend [the existing Compose smoke](../../tests/component/backend-compose-smoke.sh) with a disposable signed-JWKS fixture on the backend network. Reuse the existing Player test signing approach, scope any test issuer/certificate wiring to the test project, and use the existing loopback HTTPS probe. With starter traffic disabled, send an owner JWT to provision the profile, choose and replay one Charter, reject a conflicting Charter and reject an unauthenticated request. Restart Player and verify the same player UUID and Charter persisted. Keep the existing database, non-root, HTTPS and Trivy checks. This is an authenticated service smoke. Real browser login stays in the later Keycloak/Gateway acceptance lane.

## Opt-in browser starter demo

Start the local Gateway, Keycloak and Vue stack using the README. With Python 3
available, run the following from the repository root in the generated local demo.

```sh
python3 scripts/configure-local-starters.py
docker compose -p hollow-parley-demo \
  --env-file .local-demo/demo.env --env-file .local-demo/demo.backend.env \
  --env-file .local-demo/starter.env \
  -f compose.yaml -f compose.backend.yaml -f compose.starter.yaml -f compose.starter-demo.yaml \
  up -d --no-deps --wait player-service collection-service
docker compose -p hollow-parley-demo \
  --env-file .local-demo/demo.env --env-file .local-demo/demo.backend.env \
  -f compose.yaml -f compose.backend.yaml restart gateway
```

The helper sets up two scoped service accounts in the local Keycloak realm and
writes a short-lived Player token and Compose settings under the ignored
`.local-demo/` directory. Run it again to refresh the token in place. The
Gateway restart clears connections to the recreated containers and preserves the
Keycloak session. Default Compose still leaves starter grants disabled.

In Vue, sign up, choose a Charter, request starters, and wait for onboarding
to finish. Check all three Bond 1 starters in Collection. Add them in an
explicit order and save the team. Navigate away and back to verify that the
saved order and server validity are shown.
