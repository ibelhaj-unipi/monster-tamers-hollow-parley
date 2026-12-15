# Encounter delegation adapter

This local experiment adds an Encounter-side consumer of the proposed issuer API. Its Java classes and SQL live under `services/encounter-service/src/test`. Production configuration, recipient authorization and application migrations are unchanged. Import `DelegatedPorts` and explicitly provide a `DelegatedCredentials` bean only in an experimental launcher.

The branch additively combines the workflow acceptance baseline (`9cb5054`) and issuer proof (`4716078`). It does not update PR #60 or another published branch. The separate issuer acceptance workflow still requires the unpublished application checkout recorded in `integration/application-commit.txt` to be published before hosted execution can succeed.

## Credential lifecycle

Each call names its Encounter reservation, canonical player and one of six fixed operations. Snapshot calls require a resolving admission. Capture and Standing calls require an already recorded, pending result. The ordinary Spring Security authentication supplies a browser proof for fresh admission; settlement workers cannot create fresh delegations, even if a proof is accidentally passed to them.

The adapter recovers existing issuer metadata before creating a reservation. If a PUT acknowledgement is lost, it repeats authenticated lookup using the original Encounter ID. It commits an immutable local link before requesting an internal access token. Neither browser proofs nor service JWTs are stored in the database.

The SQL fixture adds `experimental_delegation_links` separately from Flyway V1. Install it as the Encounter migration owner, then grant the runtime role only `SELECT`, `INSERT` and `UPDATE(auth_state)` on that table. The owner must grant those privileges to the configured runtime role; the fixture does not hard-code deployment account names. Runtime cannot change the grant, player, issuer, client or deadline, delete links, or create schema objects. A database guard rejects cross-player links and reopening expired authorization or closed grants.

At the delegation deadline, renewal stops immediately. The JWT recipient's existing 30-second timestamp tolerance still applies to already issued tokens; it does not extend the delegation lifetime. Expiry and inactive grants produce retryable `AUTHORIZATION_REQUIRED`, preserving the result, receipts and pending settlement intent. There is no automatic deadline extension or replacement grant. Reauthorization after expiry remains an identity-policy decision.

Close only after Encounter has durably reached `RECONCILED`. Both the coordinator and database check that condition. A lost closure acknowledgement leaves the local link open for an idempotent retry; it never changes the reconciled gameplay result. A scheduled closure runner and production reauthorization flow are still to be implemented after the policy is agreed.

`ExperimentalDelegationIssuer` uses the private HTTPS issuer address, a configured certificate and confidential-client credentials from a private file. It validates hostname and certificate, follows no redirects, limits response bodies to 32 KiB and bounds the complete response to ten seconds. Strict JSON parsing rejects duplicate fields and malformed metadata. Public Gateway routes must continue to deny access to the private issuer endpoint.

## Verification

From `services/encounter-service`, with JDK 21 and Docker available:

```sh
sh ./mvnw -B clean test spotbugs:check
sh ./mvnw -B -Dspotbugs.includeTests=true \
  -Dspotbugs.includeFilterFile=src/test/resources/delegation/spotbugs-include.xml \
  -Dspotbugs.outputXmlFilename=delegation-spotbugs.xml spotbugs:check
```

The added tests distinguish these boundaries:

| Suite | Real infrastructure | Controlled dependencies |
| --- | --- | --- |
| `DelegatedCredentialsTests` | Coordinator logic | Issuer and persistence ports |
| `DelegationPersistenceIntegrationTests` | PostgreSQL, actual V1 migration, runtime permissions, concurrent JDBC clients, actual settlement service | Issuer and receipt providers |
| `ExperimentalDelegationIssuerTests` | HTTPS, generated certificates, hostname checks, bounded streaming transport | Issuer responses; no claim of signed-token issuance |

The existing workflow acceptance suite separately runs real Player, Collection, Encounter engine and settlement worker against its controlled signed-JWT issuer. To include it, package Player and Collection from this checkout, then run:

```sh
sh ./mvnw -B -Dencounter.workflow.live=true clean test spotbugs:check
```

The issuer's existing twelve-stage real-Keycloak proof is described in [README.md](README.md). It verifies actual token issuance and recipient snapshots, but does not execute this adapter through the complete Encounter capture/Standing workflow. That combined proof is the next integration gate; neither test group substitutes for it. No production enablement or hosted success is claimed here.
