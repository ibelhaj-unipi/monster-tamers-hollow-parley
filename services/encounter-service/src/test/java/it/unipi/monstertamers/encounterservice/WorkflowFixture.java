package it.unipi.monstertamers.encounterservice;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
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
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.random.RandomGenerator;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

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
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;
import tools.jackson.databind.JsonNode;

final class WorkflowFixture implements AutoCloseable {

    record Leaf(Path store, Path certificate, Path key, String password) { }
    record Database(String service, String name, String migrator, String migrationPassword,
                    String runtime, String runtimePassword) { }

    final Path root;
    final Map<String, Leaf> leaves = new LinkedHashMap<>();
    final Map<String, Database> databases = new LinkedHashMap<>();
    final Map<String, Process> applications = new LinkedHashMap<>();
    final Map<String, Integer> ports = new LinkedHashMap<>();
    final Map<String, Map<String, String>> environments = new LinkedHashMap<>();
    final Map<String, List<String>> arguments = new LinkedHashMap<>();
    final List<HttpsServer> proxies = new ArrayList<>();
    final Set<String> droppedAcknowledgements = ConcurrentHashMap.newKeySet();
    final Set<String> recoveredCaptures = ConcurrentHashMap.newKeySet();
    final Set<String> recoveredStanding = ConcurrentHashMap.newKeySet();
    final RSAKey signing;
    final PostgreSQLContainer postgres;
    HttpsServer identity;
    HttpClient http;
    Path trust;
    String trustPassword;
    String issuer;
    String sourceSecret = UUID.randomUUID().toString();

    WorkflowFixture(Path root) throws Exception {
        this.root = root;
        signing = new RSAKeyGenerator(2048).keyID("workflow").generate();
        postgres = new PostgreSQLContainer(DockerImageName.parse(
                "postgres:16.10-alpine3.22@sha256:029660641a0cfc575b14f336ba448fb8a75fd595d42e1fa316b9fb4378742297")
                .asCompatibleSubstituteFor("postgres"))
                .withDatabaseName("bootstrap").withUsername("workflow_bootstrap")
                .withPassword(UUID.randomUUID().toString());
        for (String service : List.of("player", "collection", "encounter")) {
            var db = new Database(service, service + "_workflow", service + "_wf_migrator",
                    UUID.randomUUID().toString(), service + "_wf_runtime", UUID.randomUUID().toString());
            databases.put(service, db);
            Path sql = switch (service) {
                case "player" -> Path.of("../../infrastructure/postgres/player-init.sql");
                case "collection" -> Path.of("../collection-service/db/collection-init.sql");
                default -> Path.of("db/encounter-init.sql");
            };
            postgres.withCopyFileToContainer(MountableFile.forHostPath(sql.toAbsolutePath(), 0644),
                    "/fixture/" + service + ".sql");
        }
    }

    void start() throws Exception {
        System.out.println("Workflow fixture directory: " + root);
        for (String service : List.of("issuer", "player", "collection", "encounter")) {
            leaves.put(service, leaf(service));
        }
        var anchors = KeyStore.getInstance("PKCS12");
        anchors.load(null, null);
        for (var entry : leaves.entrySet()) {
            try (var input = Files.newInputStream(entry.getValue().certificate())) {
                anchors.setCertificateEntry(entry.getKey(), CertificateFactory.getInstance("X.509").generateCertificate(input));
            }
        }
        trust = root.resolve("trust.p12");
        trustPassword = UUID.randomUUID().toString();
        try (var output = Files.newOutputStream(trust)) { anchors.store(output, trustPassword.toCharArray()); }
        var managers = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        managers.init(anchors);
        var context = SSLContext.getInstance("TLS");
        context.init(null, managers.getTrustManagers(), null);
        http = HttpClient.newBuilder().sslContext(context).connectTimeout(Duration.ofSeconds(3))
                .followRedirects(HttpClient.Redirect.NEVER).build();
        identity = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        identity.setHttpsConfigurator(new HttpsConfigurator(serverContext(leaves.get("issuer"))));
        issuer = "https://localhost:" + identity.getAddress().getPort();
        identity.createContext("/jwks", exchange -> {
            byte[] body = new JWKSet(signing.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (var out = exchange.getResponseBody()) { out.write(body); }
        });
        identity.createContext("/token", exchange -> {
            String expected = "Basic " + Base64.getEncoder().encodeToString(
                    ("collection-service:" + sourceSecret).getBytes(StandardCharsets.UTF_8));
            String form = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (!"POST".equals(exchange.getRequestMethod()) || !expected.equals(exchange.getRequestHeaders().getFirst("Authorization"))
                    || !form.contains("grant_type=client_credentials")) {
                exchange.sendResponseHeaders(401, -1); exchange.close(); return;
            }
            try {
                String value = token("collection-account", "collection-service",
                        List.of("player-service", "player-service-internal"), "player:onboarding:read", null);
                byte[] body = Json.write(Json.tree(Map.of("access_token", value, "token_type", "Bearer", "expires_in", 300)))
                        .getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                try (var out = exchange.getResponseBody()) { out.write(body); }
            }
            catch (Exception error) { exchange.close(); }
        });
        identity.start();
        postgres.start();
        for (var db : databases.values()) {
            try (var connection = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
                 var statement = connection.createStatement()) {
                statement.execute("CREATE DATABASE " + db.name());
            }
            var command = new ArrayList<>(List.of("env", "POSTGRES_DB=" + db.name(), "POSTGRES_USER=" + postgres.getUsername()));
            String prefix = db.service().toUpperCase(java.util.Locale.ROOT);
            command.addAll(List.of(prefix + "_DB_MIGRATION_USER=" + db.migrator(),
                    prefix + "_DB_MIGRATION_PASSWORD=" + db.migrationPassword(),
                    prefix + "_DB_RUNTIME_USER=" + db.runtime(), prefix + "_DB_RUNTIME_PASSWORD=" + db.runtimePassword(),
                    "psql", "-U", postgres.getUsername(), "-d", db.name(), "-v", "ON_ERROR_STOP=1", "-f", "/fixture/" + db.service() + ".sql"));
            assertThat(postgres.execInContainer(command.toArray(String[]::new)).getExitCode()).isZero();
            environments.put(db.service(), databaseEnvironment(db));
            ports.put(db.service(), freePort());
        }
        for (String service : List.of("player", "collection")) {
            Path jar = jar(service);
            Process migration = process(service + "-migration", List.of("-Dloader.main=it.unipi.monstertamers." + service
                    + "service." + capitalize(service) + "MigrationCommand", "-cp", jar.toString(),
                    "org.springframework.boot.loader.launch.PropertiesLauncher"), environments.get(service));
            try {
                assertThat(migration.waitFor(90, TimeUnit.SECONDS)).isTrue();
                assertThat(migration.exitValue()).as(service + " production migration").isZero();
            }
            finally { stop(migration); }
        }
        assertThat(EncounterMigrationCommand.run(environments.get("encounter"), System.err)).isZero();
        for (String service : databases.keySet()) {
            var env = environments.get(service);
            String prefix = service.toUpperCase(java.util.Locale.ROOT);
            env.remove(prefix + "_DB_MIGRATION_USER"); env.remove(prefix + "_DB_MIGRATION_PASSWORD");
            env.putAll(Map.of("SERVER_ADDRESS", "127.0.0.1", "SERVER_PORT", ports.get(service).toString(),
                    "SERVER_SSL_ENABLED", "true", "SERVER_SSL_CERTIFICATE", leaves.get(service).certificate().toString(),
                    "SERVER_SSL_CERTIFICATE_PRIVATE_KEY", leaves.get(service).key().toString(),
                    prefix + "_OIDC_ISSUER", issuer, prefix + "_OIDC_JWK_SET_URI", issuer + "/jwks",
                    prefix + "_OIDC_AUDIENCE", service + "-service"));
        }
        Path starter = root.resolve("starter.jwt"), reader = root.resolve("reader.jwt");
        credential(starter, token("player-account", "player-service", List.of("collection-service", "collection-service-internal"),
                "collection:starter-grant:write", null));
        credential(reader, token("player-receipt-account", "player-service", List.of("collection-service", "collection-service-internal"),
                "collection:capture:read", null));
        environments.get("player").putAll(Map.of("PLAYER_ONBOARDING_COLLECTION_SUBJECT", "collection-account",
                "PLAYER_ONBOARDING_COLLECTION_ORIGIN", origin("collection"), "PLAYER_ONBOARDING_COLLECTION_TOKEN_FILE", starter.toString(),
                "PLAYER_ONBOARDING_COLLECTION_CERTIFICATE", leaves.get("collection").certificate().toString()));
        arguments.put("player", List.of("-jar", jar("player").toString(), "--player.onboarding.worker-enabled=true",
                "--player.rewards.rules-version=v1.0",
                "--player.rewards.policy-digest=4d70d8e1170ff9ea387e28a5bbaff52a437f39ff863455e2f641da72f22e6515",
                "--player.rewards.internal-audience=player-service-internal", "--player.rewards.encounter-client-id=encounter-service",
                "--player.rewards.encounter-subject=encounter-account", "--player.rewards.collection-origin=" + origin("collection"),
                "--player.rewards.collection-token-file=" + reader,
                "--player.rewards.collection-certificate=" + leaves.get("collection").certificate()));
        var collection = environments.get("collection");
        collection.putAll(Map.of("COLLECTION_TLS_CERTIFICATE", leaves.get("collection").certificate().toString(),
                "COLLECTION_TLS_PRIVATE_KEY", leaves.get("collection").key().toString(), "COLLECTION_STARTER_ENABLED", "true",
                "COLLECTION_OIDC_INTERNAL_AUDIENCE", "collection-service-internal", "COLLECTION_STARTER_CALLER_AZP", "player-service",
                "COLLECTION_STARTER_CALLER_SUB", "player-account", "COLLECTION_TEAM_SNAPSHOT_CALLER_AZP", "encounter-service",
                "COLLECTION_TEAM_SNAPSHOT_CALLER_SUB", "encounter-account", "COLLECTION_RECEIPT_CALLER_AZP", "player-service",
                "COLLECTION_RECEIPT_CALLER_SUB", "player-receipt-account"));
        collection.putAll(Map.of("COLLECTION_PLAYER_PROFILE_URI", origin("player") + "/api/v1/players/me/state",
                "COLLECTION_PLAYER_ONBOARDING_URI", origin("player") + "/internal/v1/players", "COLLECTION_PLAYER_TOKEN_URI", issuer + "/token",
                "COLLECTION_PLAYER_CLIENT_ID", "collection-service", "COLLECTION_PLAYER_CLIENT_SECRET", sourceSecret,
                "COLLECTION_PLAYER_TLS_CERTIFICATE_SHA256", pin("player"), "COLLECTION_IDENTITY_TLS_CERTIFICATE_SHA256", pin("issuer"),
                "COLLECTION_JWKS_TLS_CERTIFICATE_SHA256", pin("issuer")));
        arguments.put("collection", List.of("-jar", jar("collection").toString()));
        var encounter = environments.get("encounter");
        encounter.putAll(Map.of("ENCOUNTER_COLLECTION_ORIGIN", origin("collection"),
                "ENCOUNTER_COLLECTION_CERTIFICATE", leaves.get("collection").certificate().toString(),
                "ENCOUNTER_COLLECTION_TOKEN_DIRECTORY", root.resolve("collection-tokens").toString(),
                "ENCOUNTER_PLAYER_ORIGIN", origin("player"), "ENCOUNTER_PLAYER_CERTIFICATE", leaves.get("player").certificate().toString(),
                "ENCOUNTER_PLAYER_TOKEN_DIRECTORY", root.resolve("player-tokens").toString(),
                "ENCOUNTER_SETTLEMENT_WORKER_ENABLED", "false", "ENCOUNTER_SETTLEMENT_INTERVAL_MILLIS", "500"));
        String classpath = System.getProperty("surefire.test.class.path");
        assertThat(classpath).as("Run this fixture through Maven Surefire").isNotBlank();
        arguments.put("encounter", List.of("-cp", classpath, EncounterMain.class.getName()));
        startApplication("player"); startApplication("collection");
        encounter.put("ENCOUNTER_COLLECTION_ORIGIN", recoveryProxy("collection"));
        encounter.put("ENCOUNTER_PLAYER_ORIGIN", recoveryProxy("player"));
        startApplication("encounter");
    }

    private String recoveryProxy(String service) throws Exception {
        var proxy = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        proxy.setHttpsConfigurator(new HttpsConfigurator(serverContext(leaves.get(service))));
        proxy.createContext("/", exchange -> {
            try {
                String path = exchange.getRequestURI().toString();
                var request = HttpRequest.newBuilder(URI.create(origin(service) + path)).timeout(Duration.ofSeconds(15));
                for (String header : List.of("Authorization", "Content-Type", "Accept", "Idempotency-Key")) {
                    String value = exchange.getRequestHeaders().getFirst(header);
                    if (value != null) request.header(header, value);
                }
                var response = http.send(request.method(exchange.getRequestMethod(),
                        HttpRequest.BodyPublishers.ofByteArray(exchange.getRequestBody().readAllBytes())).build(),
                        HttpResponse.BodyHandlers.ofByteArray());
                boolean receipt = path.startsWith("/internal/v1/encounter-captures/")
                        || path.startsWith("/internal/v1/encounter-standing/");
                if (receipt && exchange.getRequestMethod().equals("PUT") && response.statusCode() / 100 == 2
                        && droppedAcknowledgements.add(path)) {
                    exchange.sendResponseHeaders(503, -1);
                    return;
                }
                if (receipt && exchange.getRequestMethod().equals("GET") && response.statusCode() == 200) {
                    (service.equals("collection") ? recoveredCaptures : recoveredStanding).add(path);
                }
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(response.statusCode(), response.body().length == 0 ? -1 : response.body().length);
                if (response.body().length > 0) exchange.getResponseBody().write(response.body());
            }
            catch (Exception error) { exchange.sendResponseHeaders(503, -1); }
            finally { exchange.close(); }
        });
        proxies.add(proxy); proxy.start();
        return "https://127.0.0.1:" + proxy.getAddress().getPort();
    }

    void startApplication(String service) throws Exception {
        var application = process(service, arguments.get(service), environments.get(service));
        applications.put(service, application);
        String path = service.equals("collection") ? "/api/v1/health" : service.equals("player")
                ? "/api/v1/players/me/state" : "/api/v1/encounters?limit=1";
        for (int attempt = 0; attempt < 180; attempt++) {
            if (!application.isAlive()) throw new IllegalStateException(service + " exited; inspect " + root.resolve(service + ".log"));
            try {
                int status = http.send(HttpRequest.newBuilder(URI.create(origin(service) + path)).timeout(Duration.ofSeconds(2)).GET().build(),
                        HttpResponse.BodyHandlers.discarding()).statusCode();
                if (status == (service.equals("collection") ? 200 : 401)) return;
            }
            catch (java.io.IOException ignored) { }
            Thread.sleep(500);
        }
        throw new IllegalStateException(service + " did not become ready");
    }

    void stopApplication(String service) throws Exception { stop(applications.remove(service)); }
    String origin(String service) { return "https://127.0.0.1:" + ports.get(service); }
    String url(Database db) { return "jdbc:postgresql://127.0.0.1:" + postgres.getMappedPort(5432) + "/" + db.name(); }

    Map<String, String> databaseEnvironment(Database db) {
        String prefix = db.service().toUpperCase(java.util.Locale.ROOT) + "_DB_";
        return new LinkedHashMap<>(Map.of(prefix + "URL", url(db), prefix + "MIGRATION_USER", db.migrator(),
                prefix + "MIGRATION_PASSWORD", db.migrationPassword(), prefix + "RUNTIME_USER", db.runtime(),
                prefix + "RUNTIME_PASSWORD", db.runtimePassword()));
    }

    String scalar(String service, String sql) throws Exception {
        try (var connection = DriverManager.getConnection(url(databases.get(service)), postgres.getUsername(), postgres.getPassword());
             var statement = connection.createStatement(); var rows = statement.executeQuery(sql)) {
            assertThat(rows.next()).isTrue(); return rows.getString(1);
        }
    }

    JsonNode request(String service, String method, String path, String token, Object body, String key, int expected) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create(origin(service) + path)).timeout(Duration.ofSeconds(15));
        if (token != null) builder.header("Authorization", "Bearer " + token);
        if (key != null) builder.header("Idempotency-Key", key);
        if (body != null) builder.header("Content-Type", "application/json");
        var publisher = body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(Json.write(Json.tree(body)));
        var response = http.send(builder.method(method, publisher).build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as(method + " " + service + " " + path).isEqualTo(expected);
        return response.body().isEmpty() ? null : Json.MAPPER.readTree(response.body());
    }

    String token(String subject, String client, List<String> audiences, String scope, UUID player) throws Exception {
        var now = Instant.now();
        var claims = new JWTClaimsSet.Builder().issuer(issuer).subject(subject).audience(audiences)
                .issueTime(Date.from(now.minusSeconds(2))).expirationTime(Date.from(now.plusSeconds(300)))
                .claim("azp", client).claim("scope", scope);
        if (player != null) claims.claim("player_id", player.toString());
        var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(signing.getKeyID()).build(), claims.build());
        jwt.sign(new RSASSASigner(signing)); return jwt.serialize();
    }

    void serviceTokens(UUID player) throws Exception {
        Path collection = Files.createDirectories(root.resolve("collection-tokens"));
        Path playerDirectory = Files.createDirectories(root.resolve("player-tokens"));
        credential(collection.resolve(player + ".jwt"), token("encounter-account", "encounter-service",
                List.of("collection-service", "collection-service-internal"),
                "collection:team-snapshot:read collection:capture:write collection:capture:read", player));
        credential(playerDirectory.resolve(player + ".jwt"), token("encounter-account", "encounter-service",
                List.of("player-service", "player-service-internal"), "player:snapshot:write player:standing:write player:standing:read", player));
    }

    static void credential(Path target, String value) throws Exception {
        Path pending = Files.createTempFile(target.getParent(), ".next-", ".jwt");
        Files.writeString(pending, value);
        Files.setPosixFilePermissions(pending, PosixFilePermissions.fromString("rw-------"));
        Files.move(pending, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    private Process process(String name, List<String> args, Map<String, String> environment) throws Exception {
        var command = new ArrayList<>(List.of(java(), "-Djavax.net.ssl.trustStore=" + trust,
                "-Djavax.net.ssl.trustStorePassword=" + trustPassword, "-Djavax.net.ssl.trustStoreType=PKCS12"));
        command.addAll(args);
        var builder = new ProcessBuilder(command).redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.appendTo(root.resolve(name + ".log").toFile()));
        builder.environment().clear();
        for (String key : List.of("PATH", "LANG", "LC_ALL", "TZ", "TMPDIR")) {
            String value = System.getenv(key);
            if (value != null) builder.environment().put(key, value);
        }
        builder.environment().putAll(environment); return builder.start();
    }

    private Leaf leaf(String name) throws Exception {
        Path store = root.resolve(name + ".p12"), certificate = root.resolve(name + ".pem"), key = root.resolve(name + ".key");
        String password = UUID.randomUUID().toString();
        var command = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "keytool").toString(),
                "-genkeypair", "-alias", "server", "-keyalg", "RSA", "-keysize", "2048", "-validity", "2",
                "-dname", "CN=localhost", "-ext", "SAN=dns:localhost,ip:127.0.0.1", "-storetype", "PKCS12",
                "-keystore", store.toString(), "-storepass", password, "-keypass", password, "-noprompt")
                .redirectErrorStream(true).redirectOutput(root.resolve(name + "-keytool.log").toFile()).start();
        assertThat(command.waitFor(30, TimeUnit.SECONDS)).isTrue(); assertThat(command.exitValue()).isZero();
        var keys = KeyStore.getInstance("PKCS12");
        try (var input = Files.newInputStream(store)) { keys.load(input, password.toCharArray()); }
        Files.writeString(certificate, pem("CERTIFICATE", keys.getCertificate("server").getEncoded()));
        Files.writeString(key, pem("PRIVATE KEY", keys.getKey("server", password.toCharArray()).getEncoded()));
        Files.setPosixFilePermissions(key, PosixFilePermissions.fromString("rw-------"));
        return new Leaf(store, certificate, key, password);
    }

    private static String pem(String kind, byte[] bytes) {
        return "-----BEGIN " + kind + "-----\n" + Base64.getMimeEncoder(64, new byte[]{10}).encodeToString(bytes)
                + "\n-----END " + kind + "-----\n";
    }
    private static SSLContext serverContext(Leaf leaf) throws Exception {
        var keys = KeyStore.getInstance("PKCS12");
        try (var input = Files.newInputStream(leaf.store())) { keys.load(input, leaf.password().toCharArray()); }
        var managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        managers.init(keys, leaf.password().toCharArray());
        var context = SSLContext.getInstance("TLS"); context.init(managers.getKeyManagers(), null, null); return context;
    }
    private String pin(String name) throws Exception {
        try (var input = Files.newInputStream(leaves.get(name).certificate())) {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(
                    CertificateFactory.getInstance("X.509").generateCertificate(input).getEncoded()));
        }
    }
    private static int freePort() throws Exception { try (var socket = new ServerSocket(0)) { return socket.getLocalPort(); } }
    private static String java() { return Path.of(System.getProperty("java.home"), "bin", "java").toString(); }
    private static String capitalize(String value) { return Character.toUpperCase(value.charAt(0)) + value.substring(1); }
    private static Path jar(String service) {
        Path jar = Path.of(System.getProperty("encounter.workflow." + service + "-jar",
                "../" + service + "-service/target/" + service + "-service-0.0.1-SNAPSHOT.jar")).toAbsolutePath();
        assertThat(jar).as("Package " + service + " from this checkout first").isRegularFile(); return jar;
    }
    private static void stop(Process process) throws Exception {
        if (process == null || !process.isAlive()) return;
        process.destroy();
        if (!process.waitFor(15, TimeUnit.SECONDS)) { process.destroyForcibly(); process.waitFor(10, TimeUnit.SECONDS); }
    }
    @Override public void close() throws Exception {
        Exception failure = null;
        for (String service : List.of("encounter", "collection", "player")) {
            try { stopApplication(service); }
            catch (Exception error) { if (failure == null) failure = error; else failure.addSuppressed(error); }
        }
        try { for (var proxy : proxies) proxy.stop(0); if (identity != null) identity.stop(0); }
        finally { postgres.stop(); }
        if (failure != null) throw failure;
    }

    public static final class EncounterMain {
        public static void main(String[] args) { new SpringApplication(EncounterServiceApplication.class, Draws.class).run(args); }
    }
    @TestConfiguration(proxyBeanMethods = false)
    public static class Draws {
        @Bean @Primary RandomGenerator fixedDraws() {
            return new Random(0) {
                @Override public int nextInt(int bound) { return 0; }
            };
        }
    }
}
