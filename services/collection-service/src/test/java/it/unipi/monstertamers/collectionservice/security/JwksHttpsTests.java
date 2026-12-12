package it.unipi.monstertamers.collectionservice.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.util.UUID;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLHandshakeException;

import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;
import org.springframework.web.client.ResourceAccessException;

@ResourceLock(Resources.SYSTEM_PROPERTIES)
class JwksHttpsTests {
	@TempDir Path temporary;

	@Test
	void jwksRotationRejectsTheRetiredLeafEvenWhileItRemainsTrusted() throws Exception {
		String password = UUID.randomUUID().toString();
		var current = TlsFixture.create(temporary, "current", password);
		var next = TlsFixture.create(temporary, "next", password);
		Path trustStore = temporary.resolve("trust.p12");
		var anchors = KeyStore.getInstance("PKCS12");
		anchors.load(null, null);
		anchors.setCertificateEntry("current", current.certificate());
		anchors.setCertificateEntry("next", next.certificate());
		try (var output = Files.newOutputStream(trustStore)) {
			anchors.store(output, password.toCharArray());
		}

		String pathKey = "javax.net.ssl.trustStore";
		String passwordKey = "javax.net.ssl.trustStorePassword";
		String typeKey = "javax.net.ssl.trustStoreType";
		String oldPath = System.setProperty(pathKey, trustStore.toString());
		String oldPassword = System.setProperty(passwordKey, password);
		String oldType = System.setProperty(typeKey, "PKCS12");
		try (var currentServer = new JwksServer(current.context()); var nextServer = new JwksServer(next.context())) {
			String overlap = current.pin() + "," + next.pin();
			assertThat(fetch(currentServer.uri(), overlap)).isEqualTo(JwksServer.KEYS);
			assertThat(fetch(nextServer.uri(), overlap)).isEqualTo(JwksServer.KEYS);
			assertThat(fetch(nextServer.uri(), next.pin())).isEqualTo(JwksServer.KEYS);
			assertThatThrownBy(() -> fetch(currentServer.uri(), next.pin()))
					.isInstanceOf(ResourceAccessException.class)
					.hasCauseInstanceOf(SSLHandshakeException.class)
					.hasStackTraceContaining("TLS leaf certificate does not match");
		}
		finally {
			restoreProperty(pathKey, oldPath);
			restoreProperty(passwordKey, oldPassword);
			restoreProperty(typeKey, oldType);
		}
	}

	private static String fetch(URI uri, String pins) {
		return PinnedPlayerRestClientConfiguration.jwksRestTemplate(uri, pins, true).getForObject(uri, String.class);
	}

	private static void restoreProperty(String key, String value) {
		if (value == null) System.clearProperty(key);
		else System.setProperty(key, value);
	}

	private static final class JwksServer implements AutoCloseable {
		private static final String KEYS = "{\"keys\":[]}";
		private final HttpsServer server;

		JwksServer(SSLContext tls) throws Exception {
			server = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
			server.setHttpsConfigurator(new HttpsConfigurator(tls));
			server.createContext("/jwks", exchange -> {
				byte[] body = KEYS.getBytes(StandardCharsets.UTF_8);
				exchange.getResponseHeaders().set("Content-Type", "application/json");
				exchange.sendResponseHeaders(200, body.length);
				try (var output = exchange.getResponseBody()) {
					output.write(body);
				}
			});
			server.start();
		}

		URI uri() {
			return URI.create("https://127.0.0.1:" + server.getAddress().getPort() + "/jwks");
		}

		@Override
		public void close() {
			server.stop(0);
		}
	}
}
