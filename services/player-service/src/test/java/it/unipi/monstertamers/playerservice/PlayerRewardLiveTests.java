package it.unipi.monstertamers.playerservice;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.time.Instant;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;
import tools.jackson.databind.ObjectMapper;

/** Opt-in real HTTPS/JWKS/PostgreSQL/Postman check; never contacts a real identity provider. */
@EnabledIfSystemProperty(named = "player.reward.live", matches = "true")
class PlayerRewardLiveTests {
    @Test
    void executesRewardCollectionAgainstDisposableHttpsService() throws Exception {
        Path temporary = Files.createTempDirectory("player-reward-live-");
        Files.setPosixFilePermissions(temporary, java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));
        String password = UUID.randomUUID().toString();
        UUID playerId = UUID.randomUUID();
        String collectionToken = UUID.randomUUID().toString();
        Map<String, Object> fixtures = new LinkedHashMap<>();
        Map<String, String> values = new LinkedHashMap<>();
        var collectionRequests = new java.util.concurrent.atomic.AtomicInteger();
        buildFixtures(playerId, fixtures, values);
        SSLContext oldContext = SSLContext.getDefault();
        var oldSocketFactory = javax.net.ssl.HttpsURLConnection.getDefaultSSLSocketFactory();
        HttpsServer jwks = null;
        ConfigurableApplicationContext application = null;
        try (PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine")
                .withDatabaseName("player_db").withUsername("postgres").withPassword(password)
                .withEnv("PLAYER_DB_MIGRATION_USER", "player_migrator")
                .withEnv("PLAYER_DB_MIGRATION_PASSWORD", password)
                .withEnv("PLAYER_DB_RUNTIME_USER", "player_runtime")
                .withEnv("PLAYER_DB_RUNTIME_PASSWORD", password)
                .withCreateContainerCmdModifier(command -> command.withUser("postgres"))
                .withCopyFileToContainer(MountableFile.forHostPath(Path.of("../../infrastructure/postgres/player-init.sql").toAbsolutePath(), 0644),
                        "/docker-entrypoint-initdb.d/10-player.sql")) {
            Path store = temporary.resolve("server.p12");
            Path certificate = temporary.resolve("server.pem");
            Path log = temporary.resolve("tools.log");
            execute(log, "keytool", "-genkeypair", "-alias", "local", "-keyalg", "RSA", "-keysize", "2048", "-validity", "1",
                    "-dname", "CN=localhost", "-ext", "SAN=dns:localhost,ip:127.0.0.1", "-storetype", "PKCS12",
                    "-keystore", store.toString(), "-storepass", password);
            execute(log, "keytool", "-exportcert", "-rfc", "-alias", "local", "-keystore", store.toString(),
                    "-storepass", password, "-file", certificate.toString());
            KeyStore keys = KeyStore.getInstance("PKCS12");
            try (InputStream input = Files.newInputStream(store)) { keys.load(input, password.toCharArray()); }
            KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            kmf.init(keys, password.toCharArray());
            TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            tmf.init(keys);
            SSLContext tls = SSLContext.getInstance("TLS");
            tls.init(kmf.getKeyManagers(), tmf.getTrustManagers(), null);
            SSLContext.setDefault(tls);
            javax.net.ssl.HttpsURLConnection.setDefaultSSLSocketFactory(tls.getSocketFactory());
            RSAKey signing = new RSAKeyGenerator(2048).keyID("fixture").generate();
            byte[] publicKeys = new JWKSet(signing.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
            jwks = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            jwks.setHttpsConfigurator(new HttpsConfigurator(tls));
            jwks.createContext("/jwks", exchange -> {
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, publicKeys.length);
                try (var output = exchange.getResponseBody()) { output.write(publicKeys); }
            });
            jwks.createContext("/internal/v1/encounter-captures/", exchange -> {
                collectionRequests.incrementAndGet();
                if (!("Bearer " + collectionToken).equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
                    exchange.sendResponseHeaders(401, -1); exchange.close(); return;
                }
                String id = exchange.getRequestURI().getPath().substring(exchange.getRequestURI().getPath().lastIndexOf('/') + 1);
                Object fixture = fixtures.get(id);
                if (fixture == null) { exchange.sendResponseHeaders(404, -1); exchange.close(); return; }
                byte[] json = new ObjectMapper().writeValueAsBytes(fixture);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, json.length);
                try (var output = exchange.getResponseBody()) { output.write(json); }
            });
            jwks.start();
            String issuer = "https://127.0.0.1:" + jwks.getAddress().getPort();
            postgres.start();
            assertThat(postgres.execInContainer("id", "-u").getStdout().trim()).isNotEqualTo("0");
            assertThat(PlayerMigrationCommand.run(Map.of("PLAYER_DB_URL", postgres.getJdbcUrl(),
                    "PLAYER_DB_MIGRATION_USER", "player_migrator", "PLAYER_DB_MIGRATION_PASSWORD", password,
                    "PLAYER_DB_RUNTIME_USER", "player_runtime"), System.err)).isZero();
            try (var connection = java.sql.DriverManager.getConnection(postgres.getJdbcUrl(), "player_runtime", password)) {
                try (var insert = connection.prepareStatement("INSERT INTO player_service.players (player_id,oidc_issuer,oidc_subject) VALUES (?,?,?)")) {
                    insert.setObject(1, playerId); insert.setString(2, issuer); insert.setString(3, "disposable-player"); insert.executeUpdate();
                }
                try (var insert = connection.prepareStatement("INSERT INTO player_service.player_state (player_id) VALUES (?)")) {
                    insert.setObject(1, playerId); insert.executeUpdate();
                }
            }
            Path collectionTokenFile = temporary.resolve("collection-token");
            Files.writeString(collectionTokenFile, collectionToken);
            Map<String, Object> properties = new LinkedHashMap<>();
            properties.put("player.rewards.rules-version", "fixture-rules-v1");
            properties.put("player.rewards.policy-digest", "a5593a324b738638e898a04cc2edb314973b0b5312742cb371db7df43d8e691c");
            properties.put("player.rewards.internal-audience", "player-internal");
            properties.put("player.rewards.encounter-client-id", "encounter-service");
            properties.put("player.rewards.encounter-subject", "encounter-fixture");
            properties.put("player.rewards.collection-origin", issuer);
            properties.put("player.rewards.collection-token-file", collectionTokenFile.toString());
            properties.put("player.rewards.collection-certificate", certificate.toString());
            properties.put("server.address", "127.0.0.1"); properties.put("server.port", "0");
            properties.put("server.ssl.enabled", "true"); properties.put("server.ssl.key-store", store.toUri().toString());
            properties.put("server.ssl.key-store-password", password); properties.put("server.ssl.key-store-type", "PKCS12");
            properties.put("spring.datasource.url", postgres.getJdbcUrl());
            properties.put("spring.datasource.username", "player_runtime"); properties.put("spring.datasource.password", password);
            properties.put("spring.flyway.enabled", "false");
            properties.put("PLAYER_OIDC_ISSUER", issuer); properties.put("PLAYER_OIDC_JWK_SET_URI", issuer + "/jwks");
            properties.put("PLAYER_OIDC_AUDIENCE", "player-test");
            SpringApplication spring = new SpringApplication(PlayerServiceApplication.class);
            application = spring.run(properties.entrySet().stream()
                    .map(entry -> "--" + entry.getKey() + "=" + entry.getValue()).toArray(String[]::new));
            String origin = "https://127.0.0.1:" + ((WebServerApplicationContext) application).getWebServer().getPort();
            Instant now = Instant.now();
            values.put("baseUrl", origin);
            values.put("publicToken", token(signing, issuer, "disposable-player", null, playerId, now));
            values.put("writeToken", token(signing, issuer, "encounter-fixture", "player:standing:write", playerId, now));
            values.put("readToken", token(signing, issuer, "encounter-fixture", "player:standing:read", playerId, now));
            UUID other = UUID.randomUUID();
            values.put("otherActorToken", token(signing, issuer, "encounter-fixture", "player:standing:write", other, now));
            values.put("otherReadToken", token(signing, issuer, "encounter-fixture", "player:standing:read", other, now));
            assertRejectedTokensLeaveDatabaseUnchanged(signing, origin, values, playerId, postgres.getJdbcUrl(), password, tls);
            assertThat(collectionRequests.get()).isZero();
            Path environment = temporary.resolve("environment.json");
            new ObjectMapper().writeValue(environment.toFile(), Map.of("name", "disposable-local", "values",
                    values.entrySet().stream().map(entry -> Map.of("key", entry.getKey(), "value", entry.getValue(), "enabled", true)).toList()));
            Path report = temporary.resolve("report.json");
            execute(log, System.getProperty("player.newman", "newman"), "run",
                    "../../tests/collections/player-reward-settlement.postman_collection.json", "-e", environment.toString(),
                    "--ssl-extra-ca-certs", certificate.toString(), "--reporters", "json", "--reporter-json-export", report.toString());
            var result = new ObjectMapper().readTree(report.toFile()).path("run");
            assertThat(result.path("stats").path("requests").path("total").asInt()).isEqualTo(18);
            assertThat(result.path("stats").path("assertions").path("total").asInt()).isGreaterThanOrEqualTo(25);
            assertThat(result.path("failures").size()).isZero();
            var http = java.net.http.HttpClient.newHttpClient();
            String receiptPath = "/internal/v1/encounter-standing/" + values.get("encounter2");
            var before = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(origin + receiptPath))
                    .header("Authorization", "Bearer " + values.get("readToken")).GET().build(), java.net.http.HttpResponse.BodyHandlers.ofString());
            assertThat(before.statusCode()).isEqualTo(200);
            application.close(); application = null;
            application = new SpringApplication(PlayerServiceApplication.class).run(properties.entrySet().stream()
                    .map(entry -> "--" + entry.getKey() + "=" + entry.getValue()).toArray(String[]::new));
            String restartedOrigin = "https://127.0.0.1:" + ((WebServerApplicationContext) application).getWebServer().getPort();
            var after = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(restartedOrigin + receiptPath))
                    .header("Authorization", "Bearer " + values.get("readToken")).GET().build(), java.net.http.HttpResponse.BodyHandlers.ofString());
            assertThat(after.statusCode()).isEqualTo(200);
            assertThat(new ObjectMapper().readTree(after.body())).isEqualTo(new ObjectMapper().readTree(before.body()));
            var stateAfterRestart = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(restartedOrigin + "/api/v1/players/me/state"))
                    .header("Authorization", "Bearer " + values.get("publicToken")).GET().build(), java.net.http.HttpResponse.BodyHandlers.ofString());
            assertThat(stateAfterRestart.statusCode()).isEqualTo(200);
            assertThat(new ObjectMapper().readTree(stateAfterRestart.body()).path("standing").asText()).isEqualTo("54");
            System.out.println("Live Player reward collection: 18 requests, " + result.path("stats").path("assertions").path("total").asInt() + " assertions, zero failures; verified TLS and disposable PostgreSQL.");
        } finally {
            if (application != null) { application.close(); }
            if (jwks != null) { jwks.stop(0); }
            SSLContext.setDefault(oldContext);
            javax.net.ssl.HttpsURLConnection.setDefaultSSLSocketFactory(oldSocketFactory);
            try (var paths = Files.walk(temporary)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) { Files.deleteIfExists(path); }
            }
        }
    }

    private static void assertRejectedTokensLeaveDatabaseUnchanged(RSAKey signing, String origin,
            Map<String, String> values, UUID playerId, String databaseUrl, String password, SSLContext tls) throws Exception {
        var original = SignedJWT.parse(values.get("writeToken")).getJWTClaimsSet().toJSONObject();
        var rejected = new LinkedHashMap<String, Integer>();
        for (String field : java.util.List.of("exp", "iat")) {
            var claims = new LinkedHashMap<>(original); claims.remove(field);
            rejected.put(rawToken(signing, claims), 401);
        }
        var now = Instant.now();
        for (Map<String, Object> overrides : java.util.List.<Map<String, Object>>of(
                Map.of("iat", now.minusSeconds(120).getEpochSecond(), "exp", now.minusSeconds(45).getEpochSecond()),
                Map.of("iat", now.plusSeconds(120).getEpochSecond()),
                Map.of("exp", "not-a-timestamp"), Map.of("iat", true),
                Map.of("aud", java.util.List.of("player-internal")))) {
            var claims = new LinkedHashMap<>(original); claims.putAll(overrides);
            rejected.put(rawToken(signing, claims), 401);
        }
        for (Map<String, Object> overrides : java.util.List.<Map<String, Object>>of(
                Map.of("scope", "player:standing:read"), Map.of("player_id", UUID.randomUUID().toString()),
                Map.of("player_id", "not-a-uuid"), Map.of("azp", "collection-service", "sub", "collection-account"))) {
            var claims = new LinkedHashMap<>(original); claims.putAll(overrides);
            rejected.put(rawToken(signing, claims), 403);
        }
        rejected.put(values.get("publicToken"), 403);
        var http = java.net.http.HttpClient.newBuilder().sslContext(tls).build();
        for (var invalid : rejected.entrySet()) {
            var response = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(origin
                    + "/internal/v1/encounter-standing/" + values.get("encounter1")))
                    .header("Authorization", "Bearer " + invalid.getKey()).header("Content-Type", "application/json")
                    .PUT(java.net.http.HttpRequest.BodyPublishers.ofString(values.get("command1"))).build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).isEqualTo(invalid.getValue());
            try (var connection = java.sql.DriverManager.getConnection(databaseUrl, "player_runtime", password);
                    var state = connection.prepareStatement("SELECT standing::text,applied_result_seq::text FROM player_service.player_state WHERE player_id=?");
                    var receipts = connection.prepareStatement("SELECT count(*) FROM player_service.standing_receipts WHERE player_id=?")) {
                state.setObject(1, playerId); receipts.setObject(1, playerId);
                try (var result = state.executeQuery()) {
                    assertThat(result.next()).isTrue(); assertThat(result.getString(1)).isEqualTo("0"); assertThat(result.getString(2)).isEqualTo("0");
                }
                try (var result = receipts.executeQuery()) { assertThat(result.next()).isTrue(); assertThat(result.getInt(1)).isZero(); }
            }
        }
        System.out.println("Rejected " + rejected.size() + " signed-token/authentication cases over HTTPS; Standing, sequence and receipts remained unchanged.");
    }

    private static String rawToken(RSAKey key, Map<String, Object> claims) throws Exception {
        var jwt = new com.nimbusds.jose.JWSObject(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(),
                new com.nimbusds.jose.Payload(claims));
        jwt.sign(new RSASSASigner(key)); return jwt.serialize();
    }

    private static String token(RSAKey key, String issuer, String subject, String scope, UUID playerId, Instant now) throws Exception {
        var builder = new JWTClaimsSet.Builder().issuer(issuer).subject(subject)
                .audience(scope == null ? java.util.List.of("player-test") : java.util.List.of("player-test", "player-internal"))
                .issueTime(Date.from(now.minusSeconds(5))).notBeforeTime(Date.from(now.minusSeconds(5)))
                .expirationTime(Date.from(now.plusSeconds(300)));
        if (scope != null) builder.claim("azp", "encounter-service").claim("scope", scope).claim("player_id", playerId.toString());
        SignedJWT token = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(), builder.build());
        token.sign(new RSASSASigner(key)); return token.serialize();
    }

    private static void buildFixtures(UUID playerId, Map<String, Object> fixtures, Map<String, String> values) throws Exception {
        for (int i = 1; i <= 4; i++) {
            UUID encounter = UUID.randomUUID();
            String outcome = i == 1 ? "ACCORD" : i == 2 ? "FLAWLESS_ACCORD" : i == 3 ? "TRUCE" : "REBUFF";
            int tier = i == 2 ? 2 : i == 3 ? 3 : 1;
            Map<String, Object> receipt = collectionReceipt(playerId, encounter, Integer.toString(i), outcome, tier,
                    i == 1 ? "NEW_SPECIES" : i == 2 ? "MAX_BOND_DUPLICATE" : "NO_CAPTURE");
            fixtures.put(encounter.toString(), receipt);
            Map<String, Object> command = command(receipt);
            values.put("encounter" + i, encounter.toString());
            values.put("command" + i, new ObjectMapper().writeValueAsString(command));
            if (i == 1) {
                var withAmount = new LinkedHashMap<>(command); withAmount.put("standing", "999");
                values.put("command1WithAmount", new ObjectMapper().writeValueAsString(withAmount));
                var changed = new LinkedHashMap<>(command); changed.put("tier", 2);
                values.put("command1Changed", new ObjectMapper().writeValueAsString(changed));
            }
        }
        UUID missing = UUID.randomUUID();
        var missingReceipt = collectionReceipt(playerId, missing, "1", "ACCORD", 1, "NEW_SPECIES");
        values.put("missingEncounter", missing.toString());
        values.put("missingCommand", new ObjectMapper().writeValueAsString(command(missingReceipt)));
        UUID bad = UUID.randomUUID();
        var badReceipt = collectionReceipt(playerId, bad, "1", "ACCORD", 2, "NEW_SPECIES");
        fixtures.put(bad.toString(), badReceipt);
        var badCommand = command(badReceipt); badCommand.put("tier", 1);
        values.put("badEncounter", bad.toString());
        values.put("badCommand", new ObjectMapper().writeValueAsString(badCommand));
    }

    private static Map<String, Object> collectionReceipt(UUID player, UUID encounter, String seq, String outcome, int tier, String decision) {
        var r = new LinkedHashMap<String, Object>();
        r.put("receiptId", UUID.randomUUID().toString()); r.put("playerId", player.toString()); r.put("encounterId", encounter.toString());
        r.put("resultSeq", seq); r.put("resultDigest", java.util.HexFormat.of().formatHex(sha256(("fixture-result-" + encounter).getBytes(StandardCharsets.UTF_8)))); r.put("rulesVersion", "fixture-rules-v1");
        r.put("policyDigest", "a5593a324b738638e898a04cc2edb314973b0b5312742cb371db7df43d8e691c"); r.put("outcome", outcome); r.put("tier", tier); r.put("speciesId", UUID.randomUUID().toString());
        Integer bondBefore = decision.equals("MAX_BOND_DUPLICATE") ? Integer.valueOf(5) : null;
        Integer bondAfter = decision.equals("MAX_BOND_DUPLICATE") ? Integer.valueOf(5)
                : decision.equals("NEW_SPECIES") ? Integer.valueOf(1) : null;
        r.put("decision", decision); r.put("bondBefore", bondBefore); r.put("bondAfter", bondAfter);
        r.put("bonusEntitlement", Map.of("entitlementId", UUID.randomUUID().toString(),
                "kind", decision.equals("MAX_BOND_DUPLICATE") ? "MAX_BOND_DUPLICATE" : "NONE",
                "standingAmount", decision.equals("MAX_BOND_DUPLICATE") ? "5" : "0"));
        r.put("collectionVersion", "fixture-collection"); r.put("committedAt", "2026-11-10T00:00:00Z"); return r;
    }

    private static Map<String, Object> command(Map<String, Object> receipt) throws Exception {
        var c = new LinkedHashMap<String, Object>();
        for (String key : java.util.List.of("playerId", "encounterId", "resultSeq", "resultDigest", "rulesVersion", "policyDigest", "outcome", "tier", "speciesId")) c.put(key, receipt.get(key));
        c.put("collectionReceiptId", receipt.get("receiptId")); c.put("collectionReceiptDigest", digest(receipt)); return c;
    }

    private static String digest(Map<String, Object> receipt) throws Exception {
        var values = new java.util.ArrayList<String>();
        for (String key : java.util.List.of("receiptId", "playerId", "encounterId", "resultSeq", "resultDigest", "rulesVersion", "policyDigest", "outcome", "tier", "speciesId", "decision", "bondBefore", "bondAfter")) {
            Object value = receipt.get(key); values.add(value == null ? null : value.toString());
        }
        var bonus = (Map<?, ?>) receipt.get("bonusEntitlement");
        for (String key : java.util.List.of("entitlementId", "kind", "standingAmount")) values.add(bonus.get(key).toString());
        values.add(receipt.get("collectionVersion").toString()); values.add(receipt.get("committedAt").toString());
        return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest(new ObjectMapper().writeValueAsBytes(values)));
    }

    private static byte[] sha256(byte[] value) {
        try { return java.security.MessageDigest.getInstance("SHA-256").digest(value); }
        catch (java.security.NoSuchAlgorithmException error) { throw new IllegalStateException(error); }
    }

    private static void execute(Path log, String... arguments) throws Exception {
        Process process = new ProcessBuilder(arguments).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.appendTo(log.toFile())).start();
        try {
            assertThat(process.waitFor(90, TimeUnit.SECONDS)).as("Disposable tool completed").isTrue();
            assertThat(process.exitValue()).as("Disposable tool exit code (private log withheld)").isZero();
        } finally {
            if (process.isAlive()) { process.destroyForcibly().waitFor(5, TimeUnit.SECONDS); }
        }
    }
}
