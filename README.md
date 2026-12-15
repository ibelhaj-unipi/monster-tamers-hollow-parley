# Monster Tamers: Hollow Parley

## Get Started

The default Compose scaffold defines the Player Service and its dedicated PostgreSQL database. The local demo script prepares an opt-in HTTPS backend with Player, Collection, Keycloak and the Gateway. The frontend runs outside Docker and calls only the Gateway. This is an integration slice, not a complete backend or a statement of professor compliance.

### Prerequisites

- Git and PowerShell 7.
- Docker Engine with Docker Compose v2, with a running daemon accessible to your user.
- Java 21 (the JDK supplies `keytool` for the local service trust store).
- Node.js 20.19 or newer for the frontend.
- Java 21 for running the Player Service Maven build locally. The Maven wrapper is included, so a separate Maven installation is not required.
- Python 3 for the component test suite.
- A Docker daemon accessible to Testcontainers when running the Maven integration tests.
- Internet access to download container images and Maven dependencies on first use (and when uncached versions are needed).

### Setup

From the repository root, prepare and start the local HTTPS backend:

```sh
pwsh -File scripts/start-local-demo.ps1
```

The script generates separate database passwords, local certificates and a Java trust store under the ignored `.local-demo/` directory. It validates the Compose configuration and waits for the services to become healthy. Docker-daemon administrators can inspect container environments; this is local development configuration, not production secret management. The Keycloak realm enables browser signup, Authorization Code + PKCE, and the public Gateway/Player/Collection audiences. Keycloak has no host-published port.

Before signing in, add `.local-demo/tls/gateway.pem` to your browser or operating system's trusted roots and check that its SHA-256 fingerprint matches the one printed by the script. Keep browser certificate validation enabled; do not bypass its warning.

```sh
cd frontend
npm ci
npm run dev -- --port 5174
```

Open `http://localhost:5174`. Sign-up and sign-in redirect to Keycloak through `https://localhost:8444/auth`. Player provisioning, Charter selection, catalogue/collection reads and saving a team route through the HTTPS Gateway. The local Collection starter-grant client remains disabled by default, so a new account can show onboarding as pending and its collection will be empty until the approved service-token setup is enabled.

For the disposable opt-in starter-to-team rehearsal, follow [the browser demo runbook](docs/demo/browser-demo.md) after PR #48 is merged. It creates local service-account credentials under `.local-demo/` and enables starter traffic only through the explicit demo overlays; the default stack remains disabled.

Stop the backend without deleting its databases:

```sh
docker compose --project-name hollow-parley-demo --env-file .local-demo/demo.env --env-file .local-demo/demo.backend.env -f compose.yaml -f compose.backend.yaml down
```

`down` preserves the named Player and Collection database volumes. Do not add `--volumes` if you want to keep local data.

### Build and tests

Run the Player Service Maven build and tests from the service directory:

```sh
cd services/player-service
./mvnw clean test
cd ../..
```

Run the Player Service Compose-configuration component suite from the repository root:

```sh
python3 -m unittest discover -s tests/component/player-service -v
```

The Maven tests that use Testcontainers require a Docker daemon that Testcontainers can access. The component suite also invokes Docker Compose to parse the example configuration.

## Continuous integration

The CI workflow runs on pull request events and on pushes to `main`. The Player job uses Ubuntu 24.04 and Java 21 Temurin to run the Maven and component tests shown above, plus the pinned SpotBugs check:

```sh
cd services/player-service
./mvnw -B clean test
./mvnw -B spotbugs:check
cd ../..
python3 -m unittest discover -s tests/component/player-service -v
```

The Player job scans Maven dependencies with Trivy and uploads Surefire, SpotBugs, Trivy, and component reports as `ci-reports`. The job summary reports test counts and check outcomes.

Independent Player and Collection jobs build the runtime images from their service Dockerfiles and scan them in the runner's local Docker daemon. Both scan types fail on HIGH or CRITICAL vulnerabilities. Each image job records the built image ID and uploads its JSON report, including on vulnerability failures. Image builds and scans use no application credentials or registry pushes. The workflow source is mirrored at `docs/workflows/ci.yml`, and CI checks that the copies match.

The gate fixture job scans two disposable images from a temporary build context. It checks that the clean image passes and that the image containing a checksum-pinned Log4j test JAR fails with the vulnerability exit code and reports CVE-2021-44228. The fixture images are never started or shipped.

Both runtime images use the same digest-pinned Temurin Java 21 JRE on Alpine. CI starts each built image as UID/GID 10001 with a read-only filesystem and checks Java, CA bundles and an HTTPS response using a disposable certificate and PostgreSQL instance. The separate Collection job runs Maven verification and SpotBugs.

The Gateway job runs `../mvnw -B clean verify` from `gateway/` and verifies the opt-in Gateway/Keycloak Compose configuration. The backend Compose smoke starts Gateway and Keycloak with Player and Collection, then checks their hardened container settings, imported realm JWKS route, unauthenticated API rejection, and CORS preflight.

### Compose operations

When enabling Player reward settlement, set `player.rewards.collection-origin` to Collection's HTTPS origin, `player.rewards.collection-token-file` to the service credential path, and `player.rewards.collection-certificate` to a read-only PEM file containing Collection's current leaf. Player refuses to start with an invalid pin when this origin is configured. Replace the pin with the new server leaf and restart Player when rotating the Collection certificate.

Run these commands from the repository root:

```sh
docker compose up --build -d
docker compose ps
docker compose logs -f --tail=100
docker compose logs --tail=100 player-postgres player-migrator player-service
docker compose stop
docker compose down
```

`docker compose stop` stops containers but leaves them available to start again. `docker compose down` removes the containers and network but preserves the PostgreSQL named volume. PostgreSQL data is stored in `player-postgres-data` and survives container restarts and `docker compose down`. **Do not run `docker compose down --volumes` when the volume contains data you value; it deletes the volume and its database data.**

## Current stack and limitations

The default Compose project still runs Player and its PostgreSQL database. The opt-in backend overlay adds the Collection foundation on main and switches both application listeners to HTTPS. Collection supports authenticated catalogue access. Starter allocation and the Collection outbound pin contract are still under review in [PR #34](https://github.com/ibelhaj-unipi/monster-tamers-hollow-parley/pull/34) and [Issue #28](https://github.com/ibelhaj-unipi/monster-tamers-hollow-parley/issues/28). Use the overlay for development and integration verification.

### Start the Player and Collection foundation

Use Docker Engine with Compose v2, OpenSSL, and an HTTPS OIDC issuer trusted by the application JVMs. Keep `.env`, `.env.backend` and private key material local. Copy `.env.example` to `.env` if needed, and copy `.env.backend.example` to `.env.backend`. Replace sample credentials with distinct generated passwords, set the issuer and JWKS inputs, and supply absolute host paths for each server's PEM certificate and private key. Collection issuer and JWKS settings take a host and path without the scheme because the overlay adds `https://`.

Set `COLLECTION_JWKS_TLS_CERTIFICATE_SHA256` to the HTTPS JWKS leaf's SHA-256 digest, including when starter traffic is disabled. Set `COLLECTION_PLAYER_TLS_CERTIFICATE_SHA256` for personal Collection and team reads and ensure Collection's JVM trusts the Player certificate chain. Those routes need a browser JWT with both the Collection and Player audiences. The stock overlay keeps starter grants disabled.

For a development deployment, use a dedicated self-signed leaf per service with the matching DNS SAN, `player-service` or `collection-service`. Bind files must be readable by UID/GID `10001:10001` in the container. On Linux, make the key owned by UID 10001 with mode `0400` or `0600`, and protect the host directory and env files. The overlay mounts the files read-only. Mounting Collection's public leaf in Player also prepares the existing starter and reward pin settings. The overlay leaves those outbound clients disabled until their origins and service credential mounts can be configured against an approved provider.

```sh
backend() {
  docker compose --env-file .env --env-file .env.backend \
    -f compose.yaml -f compose.backend.yaml "$@"
}
backend config --quiet
backend up --build --wait --wait-timeout 180
backend ps -a
backend logs --tail=100 player-migrator collection-migrator
backend stop
backend down
```

Each PostgreSQL instance has a private network and its own named volume. Each migrator waits for its database, runs once under its migration role, and gates its application on successful exit. Applications receive runtime credentials and join the shared backend network. Neither database nor application publishes a host port. PostgreSQL uses the image's `postgres` account. Applications and migrators run as UID/GID 10001 with read-only filesystems and dropped capabilities. JDBC uses the isolated database networks. Database TLS and volume encryption are future deployment work.

Check that both migrators exited with code zero and both applications are healthy. Application probes verify each HTTPS listener with the mounted leaf and service hostname. A failed migrator blocks its application. Check database startup and migrator logs, and check that the PEM files exist, have the correct SAN, match their keys and are readable by UID 10001. PostgreSQL initialization SQL runs when the volume is first created. Changing an env password afterward requires rotating the corresponding database role as well. `backend down` preserves both volumes. Use `backend down --volumes` only for disposable data.

The existing Player configuration test command above also validates the backend overlay. CI runs `bash tests/component/backend-compose-smoke.sh` on a Docker runner to verify the actual containers. Run the same script on a disposable Linux host with Docker, Compose v2, OpenSSL, curl, jq, Python 3, JDK keytool and sudo. It generates credentials and TLS material, publishes temporary loopback app ports, and checks migrations, HTTPS, wrong trust, database isolation and recovery. A disposable HTTPS JWKS fixture also verifies authenticated Player provisioning, Charter replay and conflict, restart durability and owner isolation. The fixture serves keys for signed test tokens. Live Keycloak login and starter allocation are separate acceptance gates. The script removes its isolated project and volumes when finished.

### Wire the starter client after provider acceptance

After a reviewed Collection provider passes the real starter acceptance suite, add `-f compose.starter.yaml` after the backend overlay. Set `PLAYER_STARTER_TOKEN_DIRECTORY` to a dedicated host directory and `PLAYER_ONBOARDING_COLLECTION_SUBJECT` to the agreed Collection service-account subject for Player's onboarding source endpoint. The override points Player at Collection's internal HTTPS listener and uses the backend overlay's pinned Collection leaf. The default Player and backend configurations leave outbound starter calls disabled.

Mount only the Player service token in that directory as `token`. Give UID/GID `10001:10001` read access to the file and traversal access to the directory. Use issuer-signed credentials with the agreed Player service caller identity, Collection public and internal audiences, and `collection:starter-grant:write` scope. Rotate short-lived tokens by writing a restricted replacement in the same host directory and atomically renaming it over `token`. Player reads the current file on each attempt, and the directory bind exposes the replacement without restarting Player. During TLS leaf rotation, recreate Player with the new read-only pin mount after coordinating the provider certificate change. Never reuse a player login token.

### Integration points

- **Encounter:** Add its verified image, one-shot migrator and private PostgreSQL network and volume once Kumar's implementation lands. Attach the application to the backend network after its contracts are reviewed.
- **Gateway and Keycloak:** The opt-in backend overlay runs Gateway and Keycloak on the backend network. Gateway routes the reviewed public API and Keycloak public auth paths only, verifies backend TLS against the mounted service certificates, and denies private paths. Keycloak bootstrap credentials are supplied through `.env.backend`; its imported realm has no stored user credentials. Configure the approved issuer, JWKS, service audiences and per-origin certificate pins before enabling backend calls. Collection verifies JWKS certificate trust and hostname and requires a matching leaf pin.
- **Vue:** Configure the browser client with Gateway's public HTTPS URL and approved login flow once those contracts land.

### Repository structure

- `services/player-service/`: Player Service Spring Boot application, Maven wrapper, database migration, and tests.
- `services/collection-service/`: Collection service foundation, catalogue and migrations.
- `gateway/`: API Gateway application and container image.
- `frontend/`: frontend area; no frontend is included in the current stack.
- `infrastructure/`: PostgreSQL initialization SQL and the Keycloak realm import.
- `tests/component/`, `tests/integration/`, and `tests/performance/`: component, integration, and performance test areas.
- `docs/api/`: the Player Service OpenAPI specification. Architecture, completed-backlog, and testing documentation are not included yet. The local recovery workspace also contains professor source documents and an internal traceability record; neither is part of the initial publication. The professor documents remain excluded until redistribution permission is confirmed.
- `docs/team-handover.md`: team-facing status, architecture ownership, collaboration workflow, and proposed work split.
- `compose.yaml`: current local Player Service and PostgreSQL Compose configuration.
- `compose.backend.yaml`: opt-in Player and Collection foundation overlay.

### Proposed team workflow

These are proposed collaboration conventions for the repository owner and three invited collaborators, not enforced repository policy:

- Work on a feature branch; do not push directly to `main`.
- Open a pull request targeting `main`.
- Include relevant test results and implementation evidence in the pull request, and obtain at least one teammate review before merging.

The repository and GitHub protections need to be configured to enforce branch and review rules. Until those protections are configured, these rules are conventions only.
