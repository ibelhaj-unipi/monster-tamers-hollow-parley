#!/usr/bin/env bash
# Live Encounter admission and settlement against real Player and Collection providers.
# Keep ENCOUNTER_SETTLEMENT_WORKER_ENABLED=false until this check passes.
set -euo pipefail
umask 077
cd "$(dirname "$0")/../../.."
revision=$(git rev-parse --verify "${1:-HEAD}^{commit}")
runner=e33ff1cac0e6ae7bce5bd7f7ecf0e8dab3ec2dfa
fixture=tests/integration/player-collection
if ! git cat-file -e "$runner:$fixture/Acceptance.Dockerfile" 2>/dev/null; then
  echo "Fetch the pinned acceptance harness with git fetch origin test/exact-collection-acceptance" >&2
  exit 1
fi

work=$(mktemp -d)
image="encounter-live:$(basename "$work" | tr '[:upper:]' '[:lower:]')"
cleanup() {
  docker image rm "$image" >/dev/null 2>&1 || true
  rm -rf "$work"
}
trap cleanup EXIT
echo "Testing Encounter live admission/settlement at $revision with harness $runner"
export MSYS_NO_PATHCONV=1
for service in player collection; do
  git -c core.autocrlf=false archive "$revision" "services/$service-service" > "$work/$service.tar"
done
git -c core.autocrlf=false archive "$runner:$fixture" Acceptance.Dockerfile run-in-container.sh fixtures |
  tar -xf - -C "$work"

source_root=services/encounter-service/src/main/java/it/unipi/monstertamers/encounterservice
mkdir "$work/clients"
git -c core.autocrlf=false archive "$revision:$source_root" EncounterProperties.java Json.java \
  rules/{Axis,Charter,Habitat,Rarity,Stats,Trait}.java \
  client/{CaptureCommand,CapturePort,CollectionReceipt,FileServiceCredentials,HttpCaptureClient,HttpPlayerSnapshotClient,HttpStandingClient,HttpTeamSnapshotClient}.java \
  client/{PinnedTls,PlayerSnapshot,PlayerSnapshotPort,PlayerSnapshotRequest,ReceiptDigests,RemoteCallException,RemoteHttp,ServiceCredentials}.java \
  client/{StandingCommand,StandingPort,StandingReceipt,TeamSnapshot,TeamSnapshotPort,TeamSnapshotRequest,Wire}.java |
  tar -xf - -C "$work/clients"
cp tests/integration/encounter-live/EncounterLiveSettlementIT.java "$work/"
cd "$work"
cat >> Acceptance.Dockerfile <<'EOF'

COPY --chown=postgres:postgres clients/ services/player-service/src/test/java/it/unipi/monstertamers/encounterservice/
COPY --chown=postgres:postgres EncounterLiveSettlementIT.java services/player-service/src/test/java/it/unipi/monstertamers/playerservice/
RUN mvn -o -B -ntp -f services/player-service/pom.xml test-compile
COPY run-live.sh /usr/local/bin/run-collection-acceptance
EOF
sed 's/-Dtest=CollectionProviderContractTests/-Dtest=EncounterLiveSettlementIT/;s/reportNameSuffix=exact-provider/reportNameSuffix=encounter-live/' \
  run-in-container.sh > run-live.sh
cat >> run-live.sh <<'EOF'

grep -q 'Tests run: 1, Failures: 0, Errors: 0, Skipped: 0' \
  services/player-service/target/surefire-reports/*EncounterLiveSettlementIT-encounter-live.txt
cat /work/collection-jar.sha256
EOF
docker build -f Acceptance.Dockerfile -t "$image" \
  --build-arg PLAYER_SHA="$revision" --build-arg COLLECTION_SHA="$revision" \
  --build-arg PLAYER_SOURCE_SHA256="$(sha256sum player.tar | cut -d' ' -f1)" \
  --build-arg COLLECTION_SOURCE_SHA256="$(sha256sum collection.tar | cut -d' ' -f1)" .
docker run --rm --network none --cap-drop ALL --security-opt no-new-privileges "$image"
