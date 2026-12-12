#!/usr/bin/env bash
set -euo pipefail

case "$SMOKE_SERVICE" in
  player-service)
    service_prefix=PLAYER
    endpoint=/api/v1/players/me/state
    expected_status=401
    ;;
  collection-service)
    service_prefix=COLLECTION
    endpoint=/api/v1/health
    expected_status=200
    ;;
  encounter-service)
    service_prefix=ENCOUNTER
    endpoint=/api/v1/sightings/me
    expected_status=401
    ;;
  *)
    echo "Unsupported runtime smoke target: $SMOKE_SERVICE" >&2
    exit 1
    ;;
esac

fixture_dir=$(mktemp -d)
trap 'docker rm -f runtime-smoke runtime-smoke-db >/dev/null 2>&1 || true; docker network rm runtime-smoke >/dev/null 2>&1 || true; rm -rf "$fixture_dir"' EXIT

openssl req -x509 -newkey rsa:2048 -nodes -days 1 -subj /CN=localhost \
  -addext 'subjectAltName=IP:127.0.0.1' \
  -keyout "$fixture_dir/key.pem" -out "$fixture_dir/cert.pem" 2>/dev/null
chmod 755 "$fixture_dir"
sudo chown 10001:10001 "$fixture_dir/key.pem"
chmod 644 "$fixture_dir/cert.pem"

db_image=$(docker compose --env-file .env.example config --images | awk '/^postgres:/ {print; exit}')
test -n "$db_image"
docker network create runtime-smoke
docker run -d --name runtime-smoke-db --network runtime-smoke \
  -e POSTGRES_PASSWORD=runtime-smoke -e POSTGRES_DB=runtime_smoke "$db_image"
for attempt in {1..30}; do
  if docker exec runtime-smoke-db pg_isready -h 127.0.0.1 -d runtime_smoke; then break; fi
  sleep 1
done
docker exec runtime-smoke-db pg_isready -h 127.0.0.1 -d runtime_smoke

docker run -d --name runtime-smoke --network runtime-smoke \
  --read-only --tmpfs /tmp:rw,noexec,nosuid,size=64m \
  --cap-drop ALL --security-opt no-new-privileges \
  -p 127.0.0.1::8443 -v "$fixture_dir:/smoke-tls:ro" \
  -e "${service_prefix}_DB_URL=jdbc:postgresql://runtime-smoke-db:5432/runtime_smoke" \
  -e "${service_prefix}_DB_RUNTIME_USER=postgres" \
  -e "${service_prefix}_DB_RUNTIME_PASSWORD=runtime-smoke" \
  -e "${service_prefix}_OIDC_ISSUER=https://identity.invalid/issuer" \
  -e "${service_prefix}_OIDC_JWK_SET_URI=https://identity.invalid/jwks" \
  -e "${service_prefix}_OIDC_AUDIENCE=runtime-smoke" \
  -e SERVER_PORT=8443 -e SERVER_SSL_ENABLED=true \
  -e SERVER_SSL_CERTIFICATE=/smoke-tls/cert.pem \
  -e SERVER_SSL_CERTIFICATE_PRIVATE_KEY=/smoke-tls/key.pem "$IMAGE_REF"

docker exec runtime-smoke sh -ec '
  test "$(id -u):$(id -g)" = 10001:10001
  test -s /etc/ssl/certs/ca-certificates.crt
  test -s "$JAVA_HOME/lib/security/cacerts"
  java -version
'
address=$(docker port runtime-smoke 8443/tcp)
for attempt in {1..45}; do
  status=$(curl -s --max-time 2 --cacert "$fixture_dir/cert.pem" -o "$fixture_dir/response.json" \
    -w '%{http_code}' "https://$address$endpoint" || true)
  if [[ "$status" == "$expected_status" ]]; then
    if [[ "$SMOKE_SERVICE" == collection-service ]]; then
      jq -e '.status == "UP"' "$fixture_dir/response.json"
    fi
    echo "$SMOKE_SERVICE started as 10001:10001 and returned HTTPS $status."
    exit 0
  fi
  sleep 1
done
docker logs runtime-smoke
echo "Expected HTTPS $expected_status from $endpoint, got ${status:-no response}." >&2
exit 1
