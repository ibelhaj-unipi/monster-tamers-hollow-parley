# Collection provider acceptance

Run both checks from the repository root with Git, Bash, Python 3.9+ and Docker using Linux containers. Select a trusted, committed revision containing all three services. Uncommitted service changes are excluded. Both checks use isolated containers with no runtime network access beyond loopback. Building the images requires access to the pinned base images and dependencies.

## 1. Starter contract

The preserved 13-case suite lives on `test/exact-collection-acceptance`. Fetch that branch if the pinned commit is missing. Use a detached checkout because the runner verifies its own source against Git. The evidence directory must be new.

```bash
revision=$(git rev-parse HEAD)
runner=e33ff1cac0e6ae7bce5bd7f7ecf0e8dab3ec2dfa
work=$(mktemp -d)
git -c core.autocrlf=false worktree add --detach "$work/runner" "$runner"
python3 "$work/runner/tests/integration/player-collection/run_acceptance.py" \
  --player-sha "$revision" --collection-sha "$revision" --output-dir "$work/evidence"
```

Check for exit status 0 and 13 passes with zero skips. Retain the sanitized `summary.md` and `results.json` in the evidence directory. Remove the detached checkout with `git worktree remove "$work/runner"` when finished.

## 2. Named teams and capture

```bash
bash tests/integration/collection-gameplay/run.sh "$revision"
```

The script uses the same pinned fixture setup and a separate Surefire invocation. It compiles Encounter's snapshot and capture clients from the selected commit on the fixture test classpath. The build preloads dependencies with provider checks disabled. The runtime command requires one passing gameplay test with zero skips and prints the Collection JAR hash. Each check builds independently, so compare source revisions as well as recording both JAR hashes.

The test provisions two players, verifies their starter sets, saves two teams for one player, and checks name and ownership isolation. It selects a team, reorders it, rejects a stale admission, and settles a duplicate capture. After Collection restarts, replay must preserve the original snapshot and receipts. A new snapshot must reflect the new order, Bond and sequence.

The test issuer signs short-lived tokens and the test supplies an Accord result. Encounter's real file reader loads player-bound credentials from a per-player token directory. Player's retry worker runs on demand. This checks HTTPS interoperability without running Vue, Gateway, production token exchange, Encounter's game engine or its settlement scheduler. For Player snapshots plus Standing settlement, run [encounter-live](../encounter-live/README.md). See the [combined-stack checklist](../../../docs/collection-service/named-team-review.md#final-stack-acceptance) and [live settlement enablement](../../../docs/encounter-service/live-settlement.md).
