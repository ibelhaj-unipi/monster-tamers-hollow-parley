# Monster Tamers: Hollow Parley

## Get Started

The current local Compose scaffold defines a one-shot Player database migrator, the Player Service, and its dedicated PostgreSQL database. It is an interim development stack, not a complete backend or a statement of professor compliance. The Player Service has no host-published port. The app receives runtime DB credentials only; the one-shot migrator receives the schema-migration credentials.

### Prerequisites

- Git.
- Docker Engine with Docker Compose v2, with a running daemon accessible to your user.
- Java 21 for running the Player Service Maven build locally. The Maven wrapper is included, so a separate Maven installation is not required.
- Python 3 for the component test suite.
- A Docker daemon accessible to Testcontainers when running the Maven integration tests.
- Internet access to download container images and Maven dependencies on first use (and when uncached versions are needed).

### Setup

Clone the repository and enter its directory. Create local environment configuration from the example, then replace its placeholders with local values before starting Compose:

```sh
git clone <repository-url>
cd monster-tamers-hollow-parley
cp .env.example .env
```

Use distinct values for the PostgreSQL bootstrap administrator, Flyway migration role, and application runtime role. PostgreSQL receives these values during one-time role initialization, including the migration password; the long-running Player Service receives only the runtime database credentials, while the one-shot migrator receives the migration credentials. The bootstrap administrator credential is not passed to either application container. Docker-daemon administrators can inspect container environments, so this is local development configuration, not production secret management. Configure the OIDC settings for the identity provider in your local environment. Keep `.env` private and never commit it.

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

- Only a Player database migrator, Player Service, and PostgreSQL are present; the stack does not provide the required complete-backend startup.
- In this Codespace, an isolated Compose run started PostgreSQL and reported it healthy, but the one-shot migrator timed out connecting and exited before Flyway V1. The dependent Player Service container was not created because it waits for successful migration. Separately, a minimal two-container TCP test on a fresh user bridge resolved its peer name but timed out, although the listener accepted loopback connections. The exact Docker host datapath cause is unconfirmed; successful app-to-database startup has not been verified here.
- The API Gateway, Collection Service, Encounter Service, and frontend are not included.
- HTTPS/TLS is not configured, PostgreSQL JDBC TLS is not enforced, and database volume encryption at rest is not configured.
- No application host port is published, so there is no browser-facing application route in this scaffold.
- The PostgreSQL image reference has a pinned digest, but this configuration alone does not establish that the digest was independently verified.

All three Compose services are configured to run as non-root users: the Player Service and one-shot migrator use UID/GID 10001, and PostgreSQL uses its image-defined `postgres` user. Do not infer completion of requirements that this interim stack does not implement.

### Repository structure

- `services/player-service/`: Player Service Spring Boot application, Maven wrapper, database migration, and tests.
- `services/collection-service/` and `services/encounter-service/`: reserved service areas; they are not implemented in the current stack.
- `gateway/`: API Gateway area; no Gateway is included in the current stack.
- `frontend/`: frontend area; no frontend is included in the current stack.
- `infrastructure/`: PostgreSQL initialization SQL. Certificate and Keycloak configuration are not included yet.
- `tests/component/`, `tests/integration/`, and `tests/performance/`: component, integration, and performance test areas.
- `docs/api/`: the Player Service OpenAPI specification. Architecture, completed-backlog, and testing documentation are not included yet. The local recovery workspace also contains professor source documents and an internal traceability record; neither is part of the initial publication. The professor documents remain excluded until redistribution permission is confirmed.
- `docs/team-handover.md`: team-facing status, architecture ownership, collaboration workflow, and proposed work split.
- `compose.yaml`: current local Player Service and PostgreSQL Compose configuration.

### Proposed team workflow

These are proposed collaboration conventions for the repository owner and three invited collaborators, not enforced repository policy:

- Work on a feature branch; do not push directly to `main`.
- Open a pull request targeting `main`.
- Include relevant test results and implementation evidence in the pull request, and obtain at least one teammate review before merging.

The repository and GitHub protections need to be configured to enforce branch and review rules. Until those protections are configured, these rules are conventions only.
