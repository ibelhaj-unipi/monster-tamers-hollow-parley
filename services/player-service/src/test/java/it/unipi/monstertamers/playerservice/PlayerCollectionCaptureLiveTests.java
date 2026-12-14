package it.unipi.monstertamers.playerservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.CertificateFactory;
import java.sql.DriverManager;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLHandshakeException;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;
import tools.jackson.databind.json.JsonMapper;

import it.unipi.monstertamers.playerservice.reward.CollectionReceipt;
import it.unipi.monstertamers.playerservice.reward.RewardDigests;
import it.unipi.monstertamers.playerservice.reward.StandingCommand;

@EnabledIfSystemProperty(named = "player.collection.capture.live", matches = "true")
@ResourceLock(Resources.SYSTEM_PROPERTIES)
class PlayerCollectionCaptureLiveTests {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String POLICY = "4d70d8e1170ff9ea387e28a5bbaff52a437f39ff863455e2f641da72f22e6515";
    private static final String ENCOUNTER = "encounter-contract", SUBJECT = "encounter-contract-account";
    private static final String READ_CLIENT = "player-receipt-contract", READ_SUBJECT = "player-receipt-account";
    private static final List<String> PLAYER_AUD = List.of("player-contract", "player-internal-contract");
    private static final List<String> COLLECTION_AUD = List.of("collection-contract", "collection-internal-contract");
    private static final UUID SPECIES = UUID.fromString("10000000-0000-4000-8000-000000000003");

    @TempDir Path directory;

    @Test
    void realReceiptsRequireBoundCredentialsAndRecoverWithoutDuplicateStanding() throws Exception {
        Path jar = Path.of(System.getProperty("player.collection.jar",
                "../collection-service/target/collection-service-0.0.1-SNAPSHOT.jar")).toAbsolutePath();
        assertThat(jar).as("Build the Collection application before enabling this contract test").isRegularFile();
        var tls = OnboardingTlsFixture.create(directory, "capture-contract", "dns:localhost,ip:127.0.0.1");
        var anchors = KeyStore.getInstance("PKCS12");
        anchors.load(null, null);
        try (var input = Files.newInputStream(tls.certificate())) {
            anchors.setCertificateEntry("issuer", CertificateFactory.getInstance("X.509").generateCertificate(input));
        }
        try (var output = Files.newOutputStream(directory.resolve("trust.p12"))) {
            anchors.store(output, tls.password().toCharArray());
        }
        var previousTls = SSLContext.getDefault();
        var previousSockets = HttpsURLConnection.getDefaultSSLSocketFactory();
        SSLContext.setDefault(tls.context());
        HttpsURLConnection.setDefaultSSLSocketFactory(tls.context().getSocketFactory());
        var signing = new RSAKeyGenerator(2048).keyID("capture-contract").generate();
        var issuerServer = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        issuerServer.setHttpsConfigurator(new HttpsConfigurator(tls.context()));
        byte[] jwks = new JWKSet(signing.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
        issuerServer.createContext("/jwks", exchange -> {
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, jwks.length);
            try (var output = exchange.getResponseBody()) { output.write(jwks); }
        });
        issuerServer.start();
        String issuer = "https://127.0.0.1:" + issuerServer.getAddress().getPort();
        var http = HttpClient.newBuilder().sslContext(tls.context()).connectTimeout(Duration.ofSeconds(3)).build();
        Process collection = null;
        ConfigurableApplicationContext playerApplication = null;
        try (var collectionDb = database("collection"); var playerDb = database("player")) {
            collectionDb.container().start();
            playerDb.container().start();
            Path key = privateKey(tls);
            var environment = collectionDb.environment();
            var migrate = launch(jar, List.of("-Dloader.main=it.unipi.monstertamers.collectionservice.CollectionMigrationCommand",
                    "-cp", jar.toString(), "org.springframework.boot.loader.launch.PropertiesLauncher"),
                    environment, directory.resolve("collection-migration.log"), tls);
            try {
                assertThat(migrate.waitFor(60, TimeUnit.SECONDS)).as("Collection migration timed out").isTrue();
                assertThat(migrate.exitValue()).as("Collection migration; see %s", directory).isZero();
            } finally { stop(migrate); }
            environment.putAll(Map.of("SERVER_ADDRESS", "127.0.0.1", "SERVER_PORT", "0",
                    "SERVER_SSL_ENABLED", "true", "COLLECTION_TLS_CERTIFICATE", tls.certificate().toString(),
                    "COLLECTION_TLS_PRIVATE_KEY", key.toString(), "COLLECTION_OIDC_ISSUER", issuer,
                    "COLLECTION_OIDC_JWK_SET_URI", issuer + "/jwks", "COLLECTION_JWKS_TLS_CERTIFICATE_SHA256", pin(tls)));
            environment.putAll(Map.of("COLLECTION_OIDC_AUDIENCE", COLLECTION_AUD.getFirst(),
                    "COLLECTION_OIDC_INTERNAL_AUDIENCE", COLLECTION_AUD.getLast(),
                    "COLLECTION_TEAM_SNAPSHOT_CALLER_AZP", ENCOUNTER, "COLLECTION_TEAM_SNAPSHOT_CALLER_SUB", SUBJECT,
                    "COLLECTION_RECEIPT_CALLER_AZP", READ_CLIENT, "COLLECTION_RECEIPT_CALLER_SUB", READ_SUBJECT));
            // Only the migration process receives migration credentials.
            environment.remove("COLLECTION_DB_MIGRATION_USER");
            environment.remove("COLLECTION_DB_MIGRATION_PASSWORD");
            Path log = directory.resolve("collection.log");
            collection = launch(jar, List.of("-jar", jar.toString()), environment, log, tls);
            URI collectionOrigin = awaitCollection(collection, log, http);
            Path tokenFile = directory.resolve("receipt-token");
            credential(tokenFile, token(signing, issuer, READ_CLIENT, READ_SUBJECT, COLLECTION_AUD,
                    "collection:capture:read", null));
            assertThat(PlayerMigrationCommand.run(playerDb.environment(), System.err)).isZero();
            var properties = new LinkedHashMap<String, String>(playerDb.environment());
            properties.remove("PLAYER_DB_MIGRATION_USER");
            properties.remove("PLAYER_DB_MIGRATION_PASSWORD");
            properties.putAll(Map.of("server.address", "127.0.0.1", "server.port", "0",
                    "server.ssl.enabled", "true", "server.ssl.certificate", tls.certificate().toString(),
                    "server.ssl.certificate-private-key", key.toString(), "PLAYER_OIDC_ISSUER", issuer,
                    "PLAYER_OIDC_JWK_SET_URI", issuer + "/jwks", "PLAYER_OIDC_AUDIENCE", PLAYER_AUD.getFirst()));
            properties.putAll(Map.of("player.rewards.rules-version", "v1.0", "player.rewards.policy-digest", POLICY,
                    "player.rewards.internal-audience", PLAYER_AUD.getLast(), "player.rewards.encounter-client-id", ENCOUNTER,
                    "player.rewards.encounter-subject", SUBJECT, "player.rewards.collection-origin", collectionOrigin.toString(),
                    "player.rewards.collection-token-file", tokenFile.toString(),
                    "player.rewards.collection-certificate", tls.certificate().toString(), "player.onboarding.worker-enabled", "false"));
            playerApplication = new SpringApplication(PlayerServiceApplication.class).run(properties.entrySet().stream()
                    .map(e -> "--" + e.getKey() + "=" + e.getValue()).toArray(String[]::new));
            URI playerOrigin = URI.create("https://127.0.0.1:" + ((WebServerApplicationContext) playerApplication).getWebServer().getPort());
            String user = token(signing, issuer, "hollow-parley-web", "capture-contract-user",
                    List.of(PLAYER_AUD.getFirst(), COLLECTION_AUD.getFirst()), "", null);
            UUID player = UUID.fromString(JSON.readTree(send(http, playerOrigin, "POST", "/api/v1/players/me", user, "{}", 201).body())
                    .get("playerId").stringValue());
            String actor = token(signing, issuer, ENCOUNTER, SUBJECT, PLAYER_AUD, "player:standing:write", player);
            UUID first = UUID.randomUUID();
            String capture = capture(player, first, 1);
            send(http, collectionOrigin, "PUT", capturePath(first), user, capture, 403);
            send(http, collectionOrigin, "PUT", capturePath(first), token(signing, issuer, ENCOUNTER, SUBJECT,
                    List.of(COLLECTION_AUD.getLast()), "collection:capture:write", player), capture, 401);
            send(http, collectionOrigin, "PUT", capturePath(first), token(signing, issuer, ENCOUNTER, SUBJECT,
                    COLLECTION_AUD, "collection:capture:read", player), capture, 403);
            for (UUID binding : new UUID[]{null, UUID.randomUUID()}) {
                send(http, collectionOrigin, "PUT", capturePath(first), token(signing, issuer, ENCOUNTER, SUBJECT,
                        COLLECTION_AUD, "collection:capture:write", binding), capture, 403);
                send(http, playerOrigin, "POST", "/internal/v1/player-snapshots", token(signing, issuer, ENCOUNTER,
                        SUBJECT, PLAYER_AUD, "player:snapshot:write", binding), snapshot(player), 403);
            }
            send(http, playerOrigin, "POST", "/internal/v1/player-snapshots", token(signing, issuer, ENCOUNTER,
                    SUBJECT, PLAYER_AUD, "player:snapshot:write", player), snapshot(player), 422);
            assertThat(collectionDb.scalar("SELECT count(*) FROM collection_service.capture_receipt")).isZero();
            String captureActor = token(signing, issuer, ENCOUNTER, SUBJECT, COLLECTION_AUD, "collection:capture:write", player);
            String firstReceipt = send(http, collectionOrigin, "PUT", capturePath(first), captureActor, capture, 201).body();
            var firstCommand = standing(firstReceipt);
            String command = JSON.writeValueAsString(firstCommand);
            send(http, playerOrigin, "PUT", standingPath(first), token(signing, issuer, ENCOUNTER, SUBJECT,
                    List.of(PLAYER_AUD.getLast()), "player:standing:write", player), command, 401);
            for (String invalid : List.of(user, token(signing, issuer, ENCOUNTER, SUBJECT, PLAYER_AUD,
                    "player:standing:write", null), token(signing, issuer, ENCOUNTER, SUBJECT, PLAYER_AUD,
                    "player:standing:write", UUID.randomUUID()), token(signing, issuer, ENCOUNTER, SUBJECT,
                    PLAYER_AUD, "player:snapshot:write", player))) {
                send(http, playerOrigin, "PUT", standingPath(first), invalid, command, 403);
            }
            assertThat(playerDb.scalar("SELECT count(*) FROM player_service.standing_receipts")).isZero();
            String firstStanding = send(http, playerOrigin, "PUT", standingPath(first), actor, command, 201).body();
            assertThat(JSON.readTree(firstStanding).get("standingAfter").stringValue()).isEqualTo("10");
            UUID second = UUID.randomUUID();
            String secondReceipt = send(http, collectionOrigin, "PUT", capturePath(second), captureActor, capture(player, second, 2), 201).body();
            var secondCommand = standing(secondReceipt);
            stop(collection);
            send(http, playerOrigin, "PUT", standingPath(first), actor, command, 200);
            assertThat(send(http, playerOrigin, "PUT", standingPath(first), actor, command, 200).body()).isEqualTo(firstStanding);
            send(http, playerOrigin, "PUT", standingPath(second), actor, JSON.writeValueAsString(secondCommand), 503);
            assertThat(playerDb.scalar("SELECT standing::bigint FROM player_service.player_state")).isEqualTo(10);
            environment.put("SERVER_PORT", Integer.toString(collectionOrigin.getPort()));
            environment.put("COLLECTION_PLAYER_PROFILE_URI", playerOrigin + "/api/v1/players/me/state");
            environment.put("COLLECTION_PLAYER_TLS_CERTIFICATE_SHA256", pin(tls));
            collection = launch(jar, List.of("-jar", jar.toString()), environment, directory.resolve("collection-restarted.log"), tls);
            awaitCollection(collection, directory.resolve("collection-restarted.log"), http);
            String unprovisioned = token(signing, issuer, "hollow-parley-web", "unprovisioned-contract-user",
                    List.of(PLAYER_AUD.getFirst(), COLLECTION_AUD.getFirst()), "", null);
            var missing = send(http, collectionOrigin, "GET", "/api/v1/teams", unprovisioned, null, 404);
            assertThat(JSON.readTree(missing.body()).get("code").stringValue()).isEqualTo("RESOURCE_NOT_FOUND");
            assertThat(JSON.readTree(send(http, collectionOrigin, "GET", "/api/v1/teams", user, null, 200).body())
                    .get("items").isEmpty()).isTrue();
            assertThat(playerDb.scalar("SELECT count(*) FROM player_service.players")).isEqualTo(1);
            assertThat(collectionDb.scalar("SELECT count(*) FROM collection_service.team")).isZero();
            String readToken = token(signing, issuer, READ_CLIENT, READ_SUBJECT, COLLECTION_AUD, "collection:capture:read", null);
            credential(tokenFile, readToken);
            assertThat(send(http, collectionOrigin, "GET", capturePath(first), readToken, null, 200).body()).isEqualTo(firstReceipt);
            assertThat(send(http, playerOrigin, "PUT", standingPath(second), actor,
                    JSON.writeValueAsString(secondCommand), 201).body()).contains("\"standingAfter\":\"20\"");
            UUID third = UUID.randomUUID();
            var thirdCommand = standing(send(http, collectionOrigin, "PUT", capturePath(third), captureActor,
                    capture(player, third, 3), 201).body());
            var request = request(playerOrigin, "PUT", standingPath(third), actor, JSON.writeValueAsString(thirdCommand));
            var one = http.sendAsync(request, HttpResponse.BodyHandlers.ofString());
            var two = http.sendAsync(request, HttpResponse.BodyHandlers.ofString());
            var replies = List.of(one.get(15, TimeUnit.SECONDS), two.get(15, TimeUnit.SECONDS));
            assertThat(replies).extracting(HttpResponse::statusCode).containsExactlyInAnyOrder(201, 200);
            assertThat(replies.getFirst().body()).isEqualTo(replies.getLast().body());
            assertThat(playerDb.scalar("SELECT count(*) FROM player_service.standing_receipts")).isEqualTo(3);
            assertThat(playerDb.scalar("SELECT standing::bigint FROM player_service.player_state")).isEqualTo(30);
            assertThat(collectionDb.scalar("SELECT count(*) FROM collection_service.capture_receipt")).isEqualTo(3);
            assertThatThrownBy(() -> HttpClient.newBuilder().sslContext(previousTls).build().send(
                    HttpRequest.newBuilder(collectionOrigin.resolve("/api/v1/health")).GET().build(),
                    HttpResponse.BodyHandlers.discarding())).isInstanceOf(SSLHandshakeException.class);
        } finally {
            if (playerApplication != null) playerApplication.close();
            stop(collection);
            issuerServer.stop(0);
            SSLContext.setDefault(previousTls);
            HttpsURLConnection.setDefaultSSLSocketFactory(previousSockets);
        }
    }

    private String snapshot(UUID player) {
        return "{\"encounterId\":\"" + UUID.randomUUID() + "\",\"playerId\":\"" + player + "\",\"tier\":1,\"rulesVersion\":\"v1.0\"}";
    }

    private static String capture(UUID player, UUID encounter, int sequence) {
        return JSON.writeValueAsString(Map.of("playerId", player, "encounterId", encounter, "resultSeq", Integer.toString(sequence),
                "resultDigest", "a".repeat(64), "rulesVersion", "v1.0", "policyDigest", POLICY,
                "outcome", "ACCORD", "tier", 1, "speciesId", SPECIES));
    }

    private static StandingCommand standing(String json) {
        var r = JSON.readValue(json, CollectionReceipt.class);
        return new StandingCommand(r.playerId(), r.encounterId(), r.resultSeq(), r.resultDigest(), r.rulesVersion(),
                r.policyDigest(), r.outcome(), r.tier(), r.speciesId(), r.receiptId(), RewardDigests.collectionReceipt(r));
    }

    private static String capturePath(UUID id) { return "/internal/v1/encounter-captures/" + id; }
    private static String standingPath(UUID id) { return "/internal/v1/encounter-standing/" + id; }

    private static String token(RSAKey key, String issuer, String client, String subject,
            List<String> audience, String scope, UUID player) throws Exception {
        var now = Instant.now();
        var claims = new JWTClaimsSet.Builder().issuer(issuer).subject(subject).audience(audience)
                .issueTime(Date.from(now.minusSeconds(5))).expirationTime(Date.from(now.plusSeconds(300)))
                .claim("azp", client).claim("scope", scope);
        if (player != null) claims.claim("player_id", player.toString());
        var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(), claims.build());
        jwt.sign(new RSASSASigner(key));
        return jwt.serialize();
    }

    private static HttpRequest request(URI origin, String method, String path, String token, String body) {
        var request = HttpRequest.newBuilder(origin.resolve(path)).timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer " + token).header("Content-Type", "application/json")
                .header("Idempotency-Key", "capture-contract");
        return request.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body)).build();
    }

    private static HttpResponse<String> send(HttpClient http, URI origin, String method, String path,
            String token, String body, int expected) throws Exception {
        var response = http.send(request(origin, method, path, token, body), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as("%s %s: %s", method, path, response.body()).isEqualTo(expected);
        return response;
    }

    private static URI awaitCollection(Process process, Path log, HttpClient http) throws Exception {
        var port = Pattern.compile("Tomcat started on port (\\d+)");
        for (int attempt = 0; attempt < 120; attempt++) {
            if (!process.isAlive()) throw new IllegalStateException("Collection exited: " + logTail(log));
            var match = port.matcher(Files.readString(log));
            if (match.find()) {
                URI origin = URI.create("https://127.0.0.1:" + match.group(1));
                var response = http.send(HttpRequest.newBuilder(origin.resolve("/api/v1/health")).timeout(Duration.ofSeconds(2)).GET().build(),
                        HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() == 200) return origin;
            }
            Thread.sleep(500);
        }
        throw new IllegalStateException("Collection did not become ready: " + logTail(log));
    }

    private static String logTail(Path path) throws Exception {
        String contents = Files.readString(path);
        return contents.substring(Math.max(0, contents.length() - 6000));
    }

    private static Process launch(Path jar, List<String> arguments, Map<String, String> environment, Path log, OnboardingTlsFixture tls) throws Exception {
        assertThat(jar).isRegularFile();
        var command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString()));
        command.addAll(List.of("-Djavax.net.ssl.trustStore=" + tls.store().resolveSibling("trust.p12"),
                "-Djavax.net.ssl.trustStorePassword=" + tls.password(), "-Djavax.net.ssl.trustStoreType=PKCS12"));
        command.addAll(arguments);
        var builder = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile());
        builder.environment().putAll(environment);
        return builder.start();
    }

    private static void stop(Process process) throws InterruptedException {
        if (process != null && process.isAlive()) {
            process.destroy();
            if (!process.waitFor(10, TimeUnit.SECONDS)) { process.destroyForcibly(); process.waitFor(10, TimeUnit.SECONDS); }
        }
    }

    private static void credential(Path target, String token) throws Exception {
        Path next = target.resolveSibling(target.getFileName() + ".next");
        Files.writeString(next, token);
        if (Files.getFileStore(next).supportsFileAttributeView("posix")) {
            Files.setPosixFilePermissions(next, java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));
        }
        Files.move(next, target, java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    private Path privateKey(OnboardingTlsFixture tls) throws Exception {
        var keys = KeyStore.getInstance("PKCS12");
        try (var input = Files.newInputStream(tls.store())) { keys.load(input, tls.password().toCharArray()); }
        var key = keys.getKey("fixture", tls.password().toCharArray()).getEncoded();
        Path path = directory.resolve("server-key.pem");
        Files.writeString(path, "-----BEGIN PRIVATE KEY-----\n" + Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(key)
                + "\n-----END PRIVATE KEY-----\n");
        if (Files.getFileStore(path).supportsFileAttributeView("posix")) {
            Files.setPosixFilePermissions(path, java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));
        }
        return path;
    }

    private static String pin(OnboardingTlsFixture tls) throws Exception {
        try (var input = Files.newInputStream(tls.certificate())) {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(
                    CertificateFactory.getInstance("X.509").generateCertificate(input).getEncoded()));
        }
    }

    private static Database database(String prefix) {
        String migration = UUID.randomUUID().toString(), runtime = UUID.randomUUID().toString();
        var image = DockerImageName.parse("postgres:16.10-alpine3.22@sha256:029660641a0cfc575b14f336ba448fb8a75fd595d42e1fa316b9fb4378742297");
        Path init = prefix.equals("player") ? Path.of("../../infrastructure/postgres/player-init.sql")
                : Path.of("../collection-service/db/collection-init.sql");
        var container = new PostgreSQLContainer(image.asCompatibleSubstituteFor("postgres"))
                .withDatabaseName(prefix + "_contract").withUsername(prefix + "_bootstrap")
                .withPassword(UUID.randomUUID().toString())
                .withEnv(prefix.toUpperCase(java.util.Locale.ROOT) + "_DB_MIGRATION_USER", prefix + "_migrator")
                .withEnv(prefix.toUpperCase(java.util.Locale.ROOT) + "_DB_MIGRATION_PASSWORD", migration)
                .withEnv(prefix.toUpperCase(java.util.Locale.ROOT) + "_DB_RUNTIME_USER", prefix + "_runtime")
                .withEnv(prefix.toUpperCase(java.util.Locale.ROOT) + "_DB_RUNTIME_PASSWORD", runtime)
                .withCreateContainerCmdModifier(command -> command.withUser("postgres"))
                .withCopyFileToContainer(MountableFile.forHostPath(init.toAbsolutePath(), 0644), "/docker-entrypoint-initdb.d/10-roles.sql");
        return new Database(container, prefix, migration, runtime);
    }

    private record Database(PostgreSQLContainer container, String prefix, String migration, String runtime) implements AutoCloseable {
        Map<String, String> environment() {
            String key = prefix.toUpperCase(java.util.Locale.ROOT) + "_DB_";
            return new LinkedHashMap<>(Map.of(key + "URL", container.getJdbcUrl(), key + "MIGRATION_USER", prefix + "_migrator",
                    key + "MIGRATION_PASSWORD", migration, key + "RUNTIME_USER", prefix + "_runtime", key + "RUNTIME_PASSWORD", runtime));
        }
        long scalar(String query) throws Exception {
            try (var connection = DriverManager.getConnection(container.getJdbcUrl(), prefix + "_runtime", runtime);
                    var statement = connection.createStatement(); var rows = statement.executeQuery(query)) {
                assertThat(rows.next()).isTrue();
                return rows.getLong(1);
            }
        }
        @Override public void close() { container.stop(); }
    }
}
