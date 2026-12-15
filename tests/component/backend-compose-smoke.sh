#!/usr/bin/env bash
set -Eeuo pipefail
trap 'printf "Backend smoke assertion failed at line %s: %s\n" "$LINENO" "$BASH_COMMAND" >&2' ERR

cd "$(dirname "$0")/../.."
fixture=$(mktemp -d)
project="backend-smoke-$(openssl rand -hex 6)"
compose=(docker compose --project-name "$project" --env-file "$fixture/smoke.env"
  -f compose.yaml -f compose.backend.yaml -f "$fixture/probe.yaml")

cleanup() {
  local result=$?
  if (( result )); then
    "${compose[@]}" ps -a || true
    "${compose[@]}" logs --no-color --tail 80 || true
  fi
  "${compose[@]}" down --volumes --remove-orphans --rmi local >/dev/null 2>&1 || true
  docker image rm "$project-player:local" "$project-collection:local" >/dev/null 2>&1 || true
  if [[ -d "$fixture/starter-auth" ]]; then
    sudo rm -f "$fixture/starter-auth/token" "$fixture/starter-auth/.token-next"
    sudo rmdir "$fixture/starter-auth"
  fi
  rm -rf "$fixture"
}
trap cleanup EXIT

umask 077
{ cat .env.example; printf '\n'; cat .env.backend.example; } |
  grep -vE '^((PLAYER|COLLECTION)_DB_.*_PASSWORD|(PLAYER|COLLECTION|GATEWAY)_TLS_.*_FILE|DEV_TRUSTSTORE_(FILE|PASSWORD)|COLLECTION_OIDC_.*|COLLECTION_(JWKS|PLAYER)_TLS_CERTIFICATE_SHA256)=' > "$fixture/smoke.env"
printf 'GATEWAY_HOST_PORT=0\n' >> "$fixture/smoke.env"
for service in gateway player collection; do
  prefix=$(printf '%s' "$service" | tr '[:lower:]' '[:upper:]')
  if [[ "$service" == gateway ]]; then
    subject="/CN=localhost"
    san="subjectAltName=DNS:localhost,DNS:gateway,IP:127.0.0.1"
  else
    subject="/CN=$service-service"
    san="subjectAltName=DNS:$service-service"
  fi
  openssl req -x509 -newkey rsa:2048 -nodes -days 1 -subj "$subject" \
    -addext "$san" \
    -keyout "$fixture/$service.key" -out "$fixture/$service.pem" 2>/dev/null
  sudo chown 10001:10001 "$fixture/$service.key"
  chmod 644 "$fixture/$service.pem"
  {
    printf '%s_TLS_CERTIFICATE_FILE=%s/%s.pem\n' "$prefix" "$fixture" "$service"
    printf '%s_TLS_PRIVATE_KEY_FILE=%s/%s.key\n' "$prefix" "$fixture" "$service"
    if [[ "$service" != gateway ]]; then
      for role in ADMIN MIGRATION RUNTIME; do
        printf '%s_DB_%s_PASSWORD=%s\n' "$prefix" "$role" "$(openssl rand -hex 24)"
      done
    fi
  } >> "$fixture/smoke.env"
done

issuer=https://player-test-identity:8443
audience=compose-player-lifecycle
collection_audience=compose-collection
mkdir "$fixture/identity-tls"
openssl req -x509 -newkey rsa:2048 -nodes -days 1 -subj /CN=player-test-identity \
  -addext subjectAltName=DNS:player-test-identity \
  -keyout "$fixture/identity-tls/server.key" -out "$fixture/identity-tls/server.pem" 2>/dev/null
sudo chown 10001:10001 "$fixture/identity-tls/server.key"
chmod 755 "$fixture/identity-tls"
chmod 644 "$fixture/identity-tls/server.pem"
tls_pin() {
  openssl x509 -in "$1" -outform DER | openssl dgst -sha256 -r | cut -d ' ' -f1
}
jwks_pin=$(tls_pin "$fixture/identity-tls/server.pem")
{
  printf 'COLLECTION_OIDC_ISSUER_ADDRESS=%s\n' "${issuer#https://}"
  printf 'COLLECTION_OIDC_JWKS_ADDRESS=%s/keys\n' "${issuer#https://}"
  printf 'COLLECTION_OIDC_AUDIENCE=%s\n' "$collection_audience"
  printf 'COLLECTION_JWKS_TLS_CERTIFICATE_SHA256=%s\n' "$jwks_pin"
  printf 'COLLECTION_PLAYER_TLS_CERTIFICATE_SHA256=%s\n' "$(tls_pin "$fixture/player.pem")"
} >> "$fixture/smoke.env"
keytool -importcert -noprompt -alias smoke-identity -storetype PKCS12 \
  -keystore "$fixture/backend-trust.p12" -storepass changeit -file "$fixture/identity-tls/server.pem"
keytool -importcert -noprompt -alias smoke-player -storetype PKCS12 \
  -keystore "$fixture/backend-trust.p12" -storepass changeit -file "$fixture/player.pem"
chmod 644 "$fixture/backend-trust.p12"
{
  printf 'DEV_TRUSTSTORE_FILE=%s/backend-trust.p12\n' "$fixture"
  printf 'DEV_TRUSTSTORE_PASSWORD=changeit\n'
} >> "$fixture/smoke.env"
python3 tests/component/player-lifecycle-fixture.py "$fixture" "$issuer" "$audience" "$collection_audience"

cat > "$fixture/probe.yaml" <<EOF_PROBE
services:
  player-test-identity:
    image: $project-player:local
    pull_policy: never
    user: "10001:10001"
    read_only: true
    cap_drop: [ALL]
    security_opt: [no-new-privileges:true]
    networks: [backend]
    working_dir: /run/jwks
    entrypoint: [openssl, s_server, -HTTP, -quiet, -accept, "8443", -min_protocol, TLSv1.2,
                 -cert, /run/identity-tls/server.pem, -key, /run/identity-tls/server.key]
    volumes:
      - "$fixture/identity-tls:/run/identity-tls:ro"
      - "$fixture/jwks:/run/jwks:ro"
  player-service:
    image: $project-player:local
    networks: [probe]
    ports: ["127.0.0.1::8443"]
    environment:
      PLAYER_OIDC_ISSUER: $issuer
      PLAYER_OIDC_JWK_SET_URI: $issuer/keys
      PLAYER_OIDC_AUDIENCE: $audience
      SPRING_APPLICATION_JSON: '{"player":{"onboarding":{"worker-enabled":false}}}'
      JAVA_TOOL_OPTIONS: "-Djavax.net.ssl.trustStore=/run/smoke/trust.p12 -Djavax.net.ssl.trustStoreType=PKCS12 -Djavax.net.ssl.trustStorePassword=changeit"
    volumes:
      - "$fixture/backend-trust.p12:/run/smoke/trust.p12:ro"
  player-migrator:
    image: $project-player:local
  collection-service:
    image: $project-collection:local
    networks: [probe]
    ports: ["127.0.0.1::8443"]
    environment:
      JAVA_TOOL_OPTIONS: "-Djavax.net.ssl.trustStore=/run/smoke/trust.p12 -Djavax.net.ssl.trustStoreType=PKCS12 -Djavax.net.ssl.trustStorePassword=changeit"
    volumes:
      - "$fixture/backend-trust.p12:/run/smoke/trust.p12:ro"
  collection-migrator:
    image: $project-collection:local
networks:
  probe: {}
EOF_PROBE

"${compose[@]}" config --quiet
"${compose[@]}" config --format json | jq -e --arg pin "$jwks_pin" '
  .services["collection-service"].environment |
  .COLLECTION_JWKS_TLS_CERTIFICATE_SHA256 == $pin and
  .COLLECTION_STARTER_ENABLED == "false"' >/dev/null
"${compose[@]}" config --format json | jq -e '
  all(.services | to_entries[];
    if (.key == "player-service" or .key == "collection-service")
    then (.value.ports | length == 1 and .[0].host_ip == "127.0.0.1" and .[0].target == 8443)
    elif .key == "gateway"
    then (.value.ports | length == 1 and .[0].host_ip == "127.0.0.1" and .[0].target == 8443)
    else (.value.ports // [] | length == 0)
    end)' >/dev/null
"${compose[@]}" up --build --wait --wait-timeout 180

gateway=$("${compose[@]}" ps -q gateway)
keycloak=$("${compose[@]}" ps -q keycloak)
test -n "$gateway"
test -n "$keycloak"
docker inspect "$gateway" | jq -e '.[0] |
  .State.Status == "running" and
  .HostConfig.ReadonlyRootfs and
  (.HostConfig.CapDrop | index("ALL") != null) and
  (.HostConfig.PortBindings | keys == ["8443/tcp"] and
    (.["8443/tcp"] | length == 1 and .[0].HostIp == "127.0.0.1"))' >/dev/null
docker inspect "$keycloak" | jq -e '.[0] |
  .State.Health.Status == "healthy" and
  (.HostConfig.CapDrop | index("ALL") != null) and
  (.HostConfig.PortBindings | length == 0)' >/dev/null
gateway_address=$("${compose[@]}" port gateway 8443)
gateway_port=${gateway_address##*:}
gateway_url="https://localhost:$gateway_port"
gateway_curl=(curl --silent --show-error --noproxy '*' --max-time 5
  --cacert "$fixture/gateway.pem" --resolve "localhost:$gateway_port:127.0.0.1")
gateway_jwks_status=000
for attempt in {1..60}; do
  gateway_jwks_status=$("${gateway_curl[@]}" \
    -o "$fixture/gateway-jwks.json" -w '%{http_code}' \
    "$gateway_url/auth/realms/hollow-parley/protocol/openid-connect/certs" || true)
  [[ "$gateway_jwks_status" == 200 ]] && break
  sleep 2
done
test "$gateway_jwks_status" = 200
jq -e '.keys | length > 0' "$fixture/gateway-jwks.json" >/dev/null
gateway_auth_status=$("${gateway_curl[@]}" \
  -o /dev/null -w '%{http_code}' "$gateway_url/api/v1/players/me/state")
test "$gateway_auth_status" = 401
gateway_cors_status=$("${gateway_curl[@]}" \
  -D "$fixture/gateway-cors.headers" -o /dev/null -w '%{http_code}' -X OPTIONS \
  -H 'Origin: http://localhost:5174' \
  -H 'Access-Control-Request-Method: GET' \
  "$gateway_url/api/v1/players/me/state")
test "$gateway_cors_status" = 200
grep -iq '^access-control-allow-origin: http://localhost:5174' "$fixture/gateway-cors.headers"
echo "Gateway and Keycloak verified: loopback-only hardened containers, imported realm JWKS, unauthenticated API rejection, and allowed CORS preflight."

probe() {
  local service=$1 trust=$2 endpoint=$3
  shift 3
  local address port
  address=$("${compose[@]}" port "$service-service" 8443)
  port=${address##*:}
  curl --silent --show-error --noproxy '*' --max-time 5 --cacert "$fixture/$trust.pem" \
    --resolve "$service-service:$port:127.0.0.1" -o "$fixture/response.json" \
    -w '%{http_code}' "$@" "https://$service-service:$port$endpoint"
}

database_query() {
  "${compose[@]}" exec -T "$1-postgres" sh -ec '
    PGPASSWORD="$POSTGRES_PASSWORD" psql -XAtq -h 127.0.0.1 \
      -U "$POSTGRES_USER" -d "$POSTGRES_DB" -v ON_ERROR_STOP=1 -c "$1"
  ' sh "$2"
}

player_request() {
  local label=$1 expected=$2 method=$3 path=$4
  shift 4
  local status
  status=$(probe player player "/api/v1/players/me$path" -X "$method" "$@")
  if [[ "$status" != "$expected" ]]; then
    printf '%s: expected HTTP %s, got %s\n' "$label" "$expected" "$status" >&2
    return 1
  fi
}

player_lifecycle() {
  local id snapshot container started
  local owner=(-H "@$fixture/owner.headers")
  local peer=(-H "@$fixture/peer.headers")
  local charter=(-H 'Content-Type: application/json' --data '{"charter":"MEDIATOR"}')
  local different=(-H 'Content-Type: application/json' --data '{"charter":"DROVER"}')
  player_request unauthenticated 401 GET /state
  player_request wrong-audience 401 GET /state -H "@$fixture/wrong-audience.headers"
  player_request provision 201 POST '' "${owner[@]}"
  id=$(jq -er '.playerId | select(test("^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$"))' "$fixture/response.json")
  player_request provision-replay 201 POST '' "${owner[@]}"
  jq -e --arg id "$id" '.playerId == $id' "$fixture/response.json" >/dev/null
  player_request choose-charter 201 PUT /charter "${owner[@]}" "${charter[@]}"
  jq -e --arg id "$id" '.playerId == $id and .charter == "MEDIATOR" and
    .standing == "0" and .rank == 1 and .onboardingStatus == "NOT_STARTED"' "$fixture/response.json" >/dev/null
  snapshot=$(jq -cS . "$fixture/response.json")
  player_request replay-charter 200 PUT /charter "${owner[@]}" "${charter[@]}"
  test "$(jq -cS . "$fixture/response.json")" = "$snapshot"
  player_request conflicting-charter 409 PUT /charter "${owner[@]}" "${different[@]}"
  player_request unchanged-after-conflict 200 GET /state "${owner[@]}"
  test "$(jq -cS . "$fixture/response.json")" = "$snapshot"
  test "$(database_query player 'SELECT count(*) FROM player_service.players')" = 1

  container=$("${compose[@]}" ps -q player-service)
  started=$(docker inspect --format '{{.State.StartedAt}}' "$container")
  "${compose[@]}" restart player-service
  for attempt in {1..24}; do
    if [[ "$(docker inspect --format '{{.State.Health.Status}}' "$container")" == healthy ]]; then break; fi
    sleep 2
  done
  test "$(docker inspect --format '{{.State.Health.Status}}' "$container")" = healthy
  test "$(docker inspect --format '{{.State.StartedAt}}' "$container")" != "$started"
  player_request persisted-state 200 GET /state "${owner[@]}"
  test "$(jq -cS . "$fixture/response.json")" = "$snapshot"

  player_request unprovisioned-peer 404 GET /state "${peer[@]}"
  player_request peer-provision 201 POST '' "${peer[@]}"
  jq -e --arg id "$id" '.playerId != $id and (.playerId | type == "string")' "$fixture/response.json" >/dev/null
  player_request peer-targeted-override 400 PUT /charter "${peer[@]}" \
    -H 'Content-Type: application/json' --data "$(jq -cn --arg id "$id" '{playerId:$id,charter:"DROVER"}')"
  player_request peer-charter 201 PUT /charter "${peer[@]}" "${different[@]}"
  jq -e --arg id "$id" '.playerId != $id and .charter == "DROVER"' "$fixture/response.json" >/dev/null
  player_request owner-isolated 200 GET /state "${owner[@]}"
  test "$(jq -cS . "$fixture/response.json")" = "$snapshot"
  test "$(database_query player 'SELECT count(*) FROM player_service.players')" = 2
  test "$(database_query player 'SELECT count(*) FROM player_service.starter_onboarding')" = 0
  echo "Player lifecycle verified: signed JWTs, Charter replay and conflict, restart durability, and owner isolation."
}

for service in player collection; do
  if [[ "$service" == player ]]; then peer=collection; else peer=player; fi
  container=$("${compose[@]}" ps -a -q "$service-migrator")
  test "$(docker inspect --format '{{.State.Status}}:{{.State.ExitCode}}' "$container")" = exited:0
  app=$("${compose[@]}" ps -q "$service-service")
  docker inspect "$app" | jq -e '.[0] |
    .State.Health.Status == "healthy" and
    .HostConfig.ReadonlyRootfs and
    (.HostConfig.CapDrop | index("ALL") != null) and
    (.HostConfig.PortBindings | keys == ["8443/tcp"] and
      (.["8443/tcp"] | length == 1 and .[0].HostIp == "127.0.0.1"))' >/dev/null
  "${compose[@]}" exec -T "$service-service" sh -ec '
    test "$(id -u):$(id -g)" = 10001:10001
    test -r /run/tls/server.key
    nslookup -type=A "$1." 127.0.0.11
    if nslookup -type=A "$2." 127.0.0.11; then
      echo "Unexpected DNS access to $2" >&2
      exit 1
    fi
  ' sh "$service-postgres" "$peer-postgres"
  database=$("${compose[@]}" ps -q "$service-postgres")
  test "$(docker inspect --format '{{.State.Health.Status}}' "$database")" = healthy
  test "$(docker inspect --format '{{len .HostConfig.PortBindings}}' "$database")" = 0
  test "$(database_query "$service" "SELECT count(*) > 0 FROM ${service}_service.flyway_schema_history WHERE success")" = t
  "${compose[@]}" exec -T "$service-postgres" sh -ec '
    if [ "$1" = player ]; then
      user=$PLAYER_DB_RUNTIME_USER password=$PLAYER_DB_RUNTIME_PASSWORD
    else
      user=$COLLECTION_DB_RUNTIME_USER password=$COLLECTION_DB_RUNTIME_PASSWORD
    fi
    export PGPASSWORD="$password"
    psql -XAtq -h 127.0.0.1 -U "$user" -d "$POSTGRES_DB" -c "SELECT 1" | grep -qx 1
    if psql -XAtq -h 127.0.0.1 -U "$user" -d "$POSTGRES_DB" -v ON_ERROR_STOP=1 \
      -c "CREATE TABLE ${1}_service.backend_smoke_forbidden (id int)" > /tmp/backend-smoke-ddl 2>&1; then
      exit 1
    fi
    grep -q "permission denied" /tmp/backend-smoke-ddl
  ' sh "$service"
  echo "$service: PostgreSQL healthy, migration complete, runtime role restricted, network isolated and HTTPS container hardened."
done

test "$(probe player player /api/v1/players/me/state)" = 401
test "$(probe collection collection /api/v1/health)" = 200
jq -e '.status == "UP"' "$fixture/response.json"
test "$(probe collection collection '/api/v1/species?limit=1' -H "@$fixture/collection-only.headers")" = 200
jq -e '.items | length == 1' "$fixture/response.json" >/dev/null
test "$(probe collection collection '/api/v1/species?limit=1' -H "@$fixture/player-only.headers")" = 401
echo "Signed Collection catalogue request verified the stock JWKS pin with starter traffic disabled."

test "$(database_query player 'SELECT count(*) FROM player_service.players')" = 0
player_request new-identity-before-collection 404 GET /state -H "@$fixture/peer.headers"
personal_endpoints=(/api/v1/collection /api/v1/teams)
for endpoint in "${personal_endpoints[@]}"; do
  status=$(probe collection collection "$endpoint" -H "@$fixture/peer.headers")
  echo "GET $endpoint for the unprovisioned peer returned HTTP $status."
  test "$status" = 404
  jq -e '.code == "RESOURCE_NOT_FOUND"' "$fixture/response.json" >/dev/null
done
player_request new-identity-after-collection 404 GET /state -H "@$fixture/peer.headers"
test "$(database_query player 'SELECT count(*) FROM player_service.players')" = 0
test "$(probe collection collection /api/v1/collection -H "@$fixture/collection-only.headers")" = 401
echo "Collection GET left the new identity unprovisioned and the Player state lookup required the Player audience."
wrong_ca_status=0
probe collection player /api/v1/health || wrong_ca_status=$?
test "$wrong_ca_status" = 60
echo "Verified both HTTPS responses and rejection of an incorrect trust certificate."

species_before=$(database_query collection 'SELECT count(*) FROM collection_service.species')
test "$species_before" -gt 0
"${compose[@]}" restart player-postgres collection-postgres
for service in player collection; do
  for attempt in {1..30}; do
    if database_query "$service" "SELECT count(*) > 0 FROM ${service}_service.flyway_schema_history WHERE success" |
      grep -qx t; then break; fi
    sleep 1
  done
  test "$(database_query "$service" "SELECT count(*) > 0 FROM ${service}_service.flyway_schema_history WHERE success")" = t
done
test "$(database_query collection 'SELECT count(*) FROM collection_service.species')" = "$species_before"
echo "Both databases retained migration history after restart. Collection catalogue rows persisted."
player_lifecycle
for endpoint in "${personal_endpoints[@]}"; do
  status=$(probe collection collection "$endpoint" -H "@$fixture/owner.headers")
  echo "GET $endpoint for the provisioned owner returned HTTP $status."
  test "$status" = 200
  jq -e '.items == []' "$fixture/response.json" >/dev/null
done

collection_address=$("${compose[@]}" port collection-service 8443)
collection_port=${collection_address##*:}
"${compose[@]}" stop collection-service
if curl --silent --noproxy '*' --max-time 3 --cacert "$fixture/collection.pem" \
  --resolve "collection-service:$collection_port:127.0.0.1" \
  "https://collection-service:$collection_port/api/v1/health"; then
  echo "Collection unexpectedly responded while stopped" >&2
  exit 1
fi
test "$(probe player player /api/v1/players/me/state)" = 401
"${compose[@]}" up --wait --wait-timeout 90 collection-service
test "$(probe collection collection /api/v1/health)" = 200

echo "Collection recovered after restart and Player stayed available."

# Exercise the mount and rotation without creating an onboarding intent.
export PLAYER_STARTER_TOKEN_DIRECTORY="$fixture/starter-auth"
export PLAYER_ONBOARDING_COLLECTION_SUBJECT=smoke-collection-account
sudo install -d -m 0700 -o 10001 -g 10001 "$PLAYER_STARTER_TOKEN_DIRECTORY"
printf '%s' 'smoke-credential-before' > "$fixture/starter-fixture"
sudo install -m 0400 -o 10001 -g 10001 "$fixture/starter-fixture" "$PLAYER_STARTER_TOKEN_DIRECTORY/token"
starter=("${compose[@]}" -f compose.starter.yaml)
"${starter[@]}" up --no-deps --wait --wait-timeout 90 player-service
player=$("${starter[@]}" ps -q player-service)
docker inspect "$player" | jq -e '.[0].Mounts |
  any(.[]; .Destination == "/run/player-starter-auth" and .RW == false)' >/dev/null
"${starter[@]}" exec -T player-service sh -ec 'test "$(cat /run/player-starter-auth/token)" = smoke-credential-before'
printf '%s' 'smoke-credential-after' > "$fixture/starter-fixture"
sudo install -m 0400 -o 10001 -g 10001 "$fixture/starter-fixture" "$PLAYER_STARTER_TOKEN_DIRECTORY/.token-next"
sudo mv "$PLAYER_STARTER_TOKEN_DIRECTORY/.token-next" "$PLAYER_STARTER_TOKEN_DIRECTORY/token"
"${starter[@]}" exec -T player-service sh -ec 'test "$(cat /run/player-starter-auth/token)" = smoke-credential-after'
test "$("${starter[@]}" ps -q player-service)" = "$player"
echo "Player's read-only credential mount reflected atomic rotation without recreating the app."
