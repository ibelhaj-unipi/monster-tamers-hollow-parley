# Exact-revision Player–Collection acceptance

This runner uses the 13-case real-provider harness preserved at Player integration commit
`e4bd7f908a2ead9be4f2ce26c0ecf393b21d5a09`. It starts the selected Player
implementation from compiled classes, the selected Collection implementation from
its Spring Boot JAR, and a fresh loopback PostgreSQL 16 cluster. The fixture exercises
the existing authorization, TLS, no-write, credential-transmission, replay and
durability assertions. Production starter traffic stays disabled.

## Run a corrected PR #34

Use a committed checkout of this runner, Python 3.9+, Git, and a disposable Docker
environment without repository or deployment credentials. The Docker builder needs
network access to pull pinned base images and resolve Alpine and Maven dependencies.
The test container runs as a non-root user with an isolated loopback interface, no
published ports or host mounts, and disposable local credentials. The selected
commits must provide compatible Maven modules and Player test-support classes.

Set `COLLECTION_SHA` to the full reviewed PR head. Keep `PLAYER_SHA` fixed for
candidate-to-candidate comparisons. The example uses the revision that carries the
preserved baseline harness. Fetch both objects before running if they are absent
locally. The fetch below refreshes the PR ref, while the runner still requires the
explicit SHA you chose.

```sh
git fetch origin refs/pull/34/head
PLAYER_SHA=e4bd7f908a2ead9be4f2ce26c0ecf393b21d5a09
# Set COLLECTION_SHA to the 40-character commit approved for testing.
python3 tests/integration/player-collection/run_acceptance.py \
  --player-sha "$PLAYER_SHA" --collection-sha "$COLLECTION_SHA" \
  --output-dir /tmp/collection-candidate-evidence
```

If the preserved local Player commit is unavailable on your clone, use a full
Player SHA available in your repository and run the old and corrected Collection
candidates against that same SHA. Confirm fixture compatibility before relying on
the result.

The optional output directory must be new. By default the runner prints the path
of a freshly created temporary evidence directory. It writes `results.json` and
`summary.md`, including the 13 expected case names even when the suite is incomplete.
Exit code `0` requires 13 passes and a clean container exit. Code `1` means the
complete suite ran with failures. Code `2` means invalid input, a skipped or
incomplete run, or an infrastructure failure.

The runner resolves exact local Git commit objects and exports their service
directories into a fresh build context. It uses Docker build labels to verify the
commit and source-archive digest for each service before launching the image by
content ID. Reports record the two source archive hashes, the tested Player classes
and Collection JAR hashes, the runner commit, the image ID and runtime versions.
Use the same runner, service SHAs and Docker platform for repeat runs. Source hashes
and case outcomes are the primary comparison. Build timestamps and dependency
resolution can change artifact hashes across rebuilt images. Raw Surefire output,
application logs, and generated credentials stay in the disposable environment or
private temporary files and are excluded from the reports.

## Compare with 9/13

The documented historical run against Collection
`cada1be73bf5fd59997baeab4d34cf898c25d952` had 9 passes, 4 failures and no skips.
Run that SHA once with the same Player SHA and runner you will use for the corrected
candidate. Use a fresh evidence directory and compare the case statuses by name.

| Historical failing case | Required result |
| --- | --- |
| Missing authoritative Player intent | Grant returns 403 and persists no ownership or receipt. The old candidate returned 404. |
| Trusted replacement Player TLS leaf | Collection rejects the leaf without allocating. The old candidate allocated. |
| Trusted replacement token-issuer TLS leaf | Collection sends no credentials and persists no grant. The old candidate sent credentials and allocated. |
| Expired token-issuer TLS leaf | Collection sends no credentials and persists no grant. The old candidate sent credentials and allocated. |

All four must turn green while the other nine stay green. After the corrected PR
passes 13/13, attach both reports to [the integration handoff](https://github.com/ibelhaj-unipi/monster-tamers-hollow-parley/issues/21)
and validate the owner-approved leaf pin and rotation configuration in disposable
Compose before considering starter activation.

## Runner checks

```sh
python3 -m unittest discover -s tests/integration/player-collection -v
```

These checks exercise real Git archive selection, mocked Docker provenance and
exit handling, and sanitized Surefire report parsing. The existing CI paths for
service regressions and the PR #14 integration checks remain independent.

## Disposable TLS configuration

The fixture derives SHA-256 pins from the original Player and token-issuer leaf
certificates and passes them to the Collection process. Player uses the loopback
IP and the token issuer uses `localhost` so each hostname can have a distinct
pin. The fixture sets a separate JWKS pin from the leaf serving the signing keys
and enables starter traffic only in the disposable Collection process. The
replacement tests swap the presented leaf while keeping the original pins.
Deployment startup and rotation checks are tracked in #28.
