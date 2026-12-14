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
@EnabledIfSystemProperty(named = "player.live", matches = "true")
class PlayerLiveComponentTests {
    @Test
    void executesExistingNineRequestCollectionAgainstDisposableHttpsService() throws Exception {
        Path temporary = Files.createTempDirectory("player-live-");
        Files.setPosixFilePermissions(temporary, java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));
        String password = UUID.randomUUID().toString();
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
            RSAKey wrong = new RSAKeyGenerator(2048).keyID("fixture").generate();
            byte[] publicKeys = new JWKSet(signing.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
            jwks = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            jwks.setHttpsConfigurator(new HttpsConfigurator(tls));
            jwks.createContext("/jwks", exchange -> {
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, publicKeys.length);
                try (var output = exchange.getResponseBody()) { output.write(publicKeys); }
            });
            jwks.start();
            String issuer = "https://127.0.0.1:" + jwks.getAddress().getPort();
            postgres.start();
            assertThat(postgres.execInContainer("id", "-u").getStdout().trim()).isNotEqualTo("0");
            assertThat(PlayerMigrationCommand.run(Map.of("PLAYER_DB_URL", postgres.getJdbcUrl(),
                    "PLAYER_DB_MIGRATION_USER", "player_migrator", "PLAYER_DB_MIGRATION_PASSWORD", password,
                    "PLAYER_DB_RUNTIME_USER", "player_runtime"), System.err)).isZero();
            Map<String, Object> properties = new LinkedHashMap<>();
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
            Map<String, String> values = new LinkedHashMap<>();
            values.put("baseUrl", origin);
            values.put("validToken", token(signing, issuer, "player-test", now.minusSeconds(5), now.plusSeconds(300)));
            values.put("malformedToken", "not-a-jwt");
            values.put("wrongIssuerToken", token(signing, issuer + "/wrong", "player-test", now.minusSeconds(5), now.plusSeconds(300)));
            values.put("wrongAudienceToken", token(signing, issuer, "wrong-audience", now.minusSeconds(5), now.plusSeconds(300)));
            values.put("expiredToken", token(signing, issuer, "player-test", now.minusSeconds(600), now.minusSeconds(300)));
            values.put("futureToken", token(signing, issuer, "player-test", now.plusSeconds(300), now.plusSeconds(600)));
            values.put("invalidSignatureToken", token(wrong, issuer, "player-test", now.minusSeconds(5), now.plusSeconds(300)));
            Path environment = temporary.resolve("environment.json");
            new ObjectMapper().writeValue(environment.toFile(), Map.of("name", "disposable-local", "values",
                    values.entrySet().stream().map(entry -> Map.of("key", entry.getKey(), "value", entry.getValue(), "enabled", true)).toList()));
            Path report = temporary.resolve("report.json");
            execute(log, System.getProperty("player.newman", "newman"), "run",
                    "../../tests/collections/player-service.postman_collection.json", "-e", environment.toString(),
                    "--ssl-extra-ca-certs", certificate.toString(), "--reporters", "json", "--reporter-json-export", report.toString());
            var result = new ObjectMapper().readTree(report.toFile()).path("run");
            assertThat(result.path("stats").path("requests").path("total").asInt()).isEqualTo(9);
            assertThat(result.path("stats").path("assertions").path("total").asInt()).isEqualTo(14);
            assertThat(result.path("failures").size()).isZero();
            System.out.println("Live Player collection: 9 requests, 14 assertions, zero failures; verified TLS and disposable PostgreSQL.");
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

    private static String token(RSAKey key, String issuer, String audience, Instant notBefore, Instant expires) throws Exception {
        var claims = new JWTClaimsSet.Builder().issuer(issuer).subject("disposable-player").audience(audience)
                .issueTime(Date.from(notBefore)).notBeforeTime(Date.from(notBefore)).expirationTime(Date.from(expires)).build();
        SignedJWT token = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(), claims);
        token.sign(new RSASSASigner(key));
        return token.serialize();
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
