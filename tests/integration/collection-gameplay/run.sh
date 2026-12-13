#!/usr/bin/env bash
# Supplemental check. Run the independent 13-case starter gate as well.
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
image="collection-gameplay:$(basename "$work" | tr '[:upper:]' '[:lower:]')"
cleanup() {
  docker image rm "$image" >/dev/null 2>&1 || true
  rm -rf "$work"
}
trap cleanup EXIT
echo "Testing Player, Collection and Encounter clients at $revision with harness $runner"
export MSYS_NO_PATHCONV=1
for service in player collection; do
  git -c core.autocrlf=false archive "$revision" "services/$service-service" > "$work/$service.tar"
done
git -c core.autocrlf=false archive "$runner:$fixture" Acceptance.Dockerfile run-in-container.sh fixtures |
  tar -xf - -C "$work"

# Compile the real Encounter adapters on the fixture test classpath only.
source_root=services/encounter-service/src/main/java/it/unipi/monstertamers/encounterservice
mkdir "$work/clients"
git -c core.autocrlf=false archive "$revision:$source_root" EncounterProperties.java Json.java \
  rules/{Axis,Habitat,Rarity,Stats,Trait}.java \
  client/{CaptureCommand,CapturePort,CollectionReceipt,FileServiceCredentials,HttpCaptureClient,HttpTeamSnapshotClient}.java \
  client/{PinnedTls,RemoteCallException,RemoteHttp,ServiceCredentials,TeamSnapshot,TeamSnapshotPort,TeamSnapshotRequest,Wire}.java |
  tar -xf - -C "$work/clients"
cp tests/integration/collection-gameplay/CollectionGameplayIT.java "$work/"
cd "$work"
cat >> Acceptance.Dockerfile <<'EOF'

COPY --chown=postgres:postgres clients/ services/player-service/src/test/java/it/unipi/monstertamers/encounterservice/
COPY --chown=postgres:postgres CollectionGameplayIT.java services/player-service/src/test/java/it/unipi/monstertamers/playerservice/
RUN mvn -o -B -ntp -f services/player-service/pom.xml test-compile
COPY run-gameplay.sh /usr/local/bin/run-collection-acceptance
EOF
# Reuse the isolated PostgreSQL setup, with a separate Surefire selector and report.
sed 's/-Dtest=CollectionProviderContractTests/-Dtest=CollectionGameplayIT/;s/reportNameSuffix=exact-provider/reportNameSuffix=gameplay/' \
  run-in-container.sh > run-gameplay.sh
cat >> run-gameplay.sh <<'EOF'

grep -q 'Tests run: 1, Failures: 0, Errors: 0, Skipped: 0' \
  services/player-service/target/surefire-reports/*CollectionGameplayIT-gameplay.txt
cat /work/collection-jar.sha256
EOF
docker build -f Acceptance.Dockerfile -t "$image" \
  --build-arg PLAYER_SHA="$revision" --build-arg COLLECTION_SHA="$revision" \
  --build-arg PLAYER_SOURCE_SHA256="$(sha256sum player.tar | cut -d' ' -f1)" \
  --build-arg COLLECTION_SOURCE_SHA256="$(sha256sum collection.tar | cut -d' ' -f1)" .
docker run --rm --network none --cap-drop ALL --security-opt no-new-privileges "$image"
