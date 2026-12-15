package it.unipi.monstertamers.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.time.Duration;
import java.util.UUID;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.TrustManagerFactory;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "server.address=127.0.0.1",
    "server.ssl.enabled=true",
    "server.ssl.key-store-type=PKCS12"
})
class GatewayHttpsTests {
    @LocalServerPort
    private int port;

    private static final String PASSWORD = UUID.randomUUID().toString();
    private static Path store;

    @DynamicPropertySource
    static void httpsProperties(DynamicPropertyRegistry registry) throws Exception {
        // A temporary localhost-only certificate keeps the test independent of developer TLS files.
        Path directory = Files.createTempDirectory("gateway-https-");
        directory.toFile().deleteOnExit();
        store = directory.resolve("test.p12");
        store.toFile().deleteOnExit();
        String executable = System.getProperty("os.name").startsWith("Windows") ? "keytool.exe" : "keytool";
        var command = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", executable).toString(),
            "-genkeypair", "-alias", "gateway", "-keyalg", "RSA", "-keysize", "2048", "-validity", "2",
            "-dname", "CN=localhost", "-ext", "SAN=dns:localhost", "-storetype", "PKCS12",
            "-keystore", store.toString(), "-storepass:env", "TEST_STORE_PASSWORD", "-noprompt");
        command.environment().put("TEST_STORE_PASSWORD", PASSWORD);
        assertThat(command.inheritIO().start().waitFor()).isZero();
        registry.add("server.ssl.key-store", () -> store.toUri().toString());
        registry.add("server.ssl.key-store-password", () -> PASSWORD);
    }

    private static SSLContext testTrust() throws Exception {
        KeyStore keys = KeyStore.getInstance("PKCS12");
        try (InputStream input = Files.newInputStream(store)) {
            keys.load(input, PASSWORD.toCharArray());
        }
        KeyStore trust = KeyStore.getInstance("PKCS12");
        trust.load(null, null);
        trust.setCertificateEntry("gateway", keys.getCertificate("gateway"));
        var managers = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        managers.init(trust);
        var context = SSLContext.getInstance("TLS");
        context.init(null, managers.getTrustManagers(), null);
        return context;
    }

    private HttpRequest request(String host) {
        return HttpRequest.newBuilder(URI.create("https://" + host + ":" + port + "/api/v1/players/me/state"))
            .timeout(Duration.ofSeconds(10)).GET().build();
    }

    @Test
    void trustedLocalhostReturnsCorrelatedJsonAndOtherHostsAreRejected() throws Exception {
        try (var client = HttpClient.newBuilder().sslContext(testTrust()).build()) {
            var response = client.send(request("localhost"), HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).isEqualTo(401);
            assertThat(response.headers().firstValue("Content-Type").orElseThrow()).startsWith("application/json");
            var id = response.headers().firstValue("X-Correlation-Id").orElseThrow();
            assertThat(id).isNotBlank();
            assertThat(response.body()).contains("\"correlationId\":\"" + id + "\"", "\"code\":\"UNAUTHENTICATED\"");
            assertThatThrownBy(() -> client.send(request("127.0.0.1"), HttpResponse.BodyHandlers.discarding()))
                .isInstanceOf(SSLHandshakeException.class);
        }
    }

    @Test
    void defaultTrustRejectsTheDisposableCertificate() {
        try (var client = HttpClient.newHttpClient()) {
            assertThatThrownBy(() -> client.send(request("localhost"), HttpResponse.BodyHandlers.discarding()))
                .isInstanceOf(SSLHandshakeException.class);
        }
    }
}
