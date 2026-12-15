package it.unipi.monstertamers.encounterservice.client;

import static org.assertj.core.api.Assertions.*;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;

import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import it.unipi.monstertamers.encounterservice.Json;
import it.unipi.monstertamers.encounterservice.delegation.DelegatedCredentials.State;

class ExperimentalDelegationIssuerTests {

	@TempDir static Path files;
	static Path certificate;
	static Path otherCertificate;
	static Path secretFile;
	static String clientSecret;
	static SSLContext serverTls;
	final UUID encounter = UUID.randomUUID();
	final UUID player = UUID.randomUUID();
	final UUID grant = UUID.randomUUID();
	final List<Seen> seen = new CopyOnWriteArrayList<>();
	final CountDownLatch releaseBody = new CountDownLatch(1);
	HttpsServer server;
	ExecutorService executor;
	volatile int status;
	volatile String response;
	volatile boolean stalled;
	volatile String redirect;

	record Seen(String method, String path, String authorization, String body) { }

	@BeforeAll
	static void certificates() throws Exception {
		clientSecret = UUID.randomUUID().toString();
		secretFile = files.resolve("issuer-client.secret");
		Files.writeString(secretFile, clientSecret);
		for (String name : List.of("trusted", "untrusted")) {
			Path store = files.resolve(name + ".p12");
			String password = UUID.randomUUID().toString();
			command("-genkeypair", "-alias", "server", "-keyalg", "RSA", "-keysize", "2048",
					"-storetype", "PKCS12", "-keystore", store.toString(), "-storepass", password,
					"-dname", "CN=localhost", "-ext", "SAN=dns:localhost", "-validity", "1", "-noprompt");
			command("-exportcert", "-alias", "server", "-keystore", store.toString(), "-storepass", password,
					"-rfc", "-file", files.resolve(name + ".pem").toString());
			if (name.equals("trusted")) {
				KeyStore keys = KeyStore.getInstance("PKCS12");
				try (var input = Files.newInputStream(store)) { keys.load(input, password.toCharArray()); }
				KeyManagerFactory managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
				managers.init(keys, password.toCharArray());
				serverTls = SSLContext.getInstance("TLS");
				serverTls.init(managers.getKeyManagers(), null, null);
			}
		}
		certificate = files.resolve("trusted.pem");
		otherCertificate = files.resolve("untrusted.pem");
	}

	private static void command(String... arguments) throws Exception {
		var args = new java.util.ArrayList<String>();
		args.add(Path.of(System.getProperty("java.home"), "bin", "keytool").toString());
		args.addAll(List.of(arguments));
		Path output = files.resolve("keytool.log");
		Process process = new ProcessBuilder(args).redirectErrorStream(true).redirectOutput(output.toFile()).start();
		assertThat(process.waitFor(20, TimeUnit.SECONDS)).isTrue();
		assertThat(process.exitValue()).as("keytool fixture generation").isZero();
	}

	@BeforeEach
	void start() throws Exception {
		status = 200;
		response = metadata("ACTIVE");
		server = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.setHttpsConfigurator(new HttpsConfigurator(serverTls));
		executor = Executors.newVirtualThreadPerTaskExecutor();
		server.setExecutor(executor);
		server.createContext("/", exchange -> {
			try (exchange) {
				seen.add(new Seen(exchange.getRequestMethod(), exchange.getRequestURI().getPath(),
						exchange.getRequestHeaders().getFirst("Authorization"),
						new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
				if (redirect != null) { exchange.getResponseHeaders().set("Location", redirect); }
				exchange.getResponseHeaders().set("Content-Type", "application/json");
				byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
				exchange.sendResponseHeaders(status, bytes.length);
				if (stalled) {
					exchange.getResponseBody().write(bytes, 0, 1);
					exchange.getResponseBody().flush();
					try { releaseBody.await(5, TimeUnit.SECONDS); }
					catch (InterruptedException error) { Thread.currentThread().interrupt(); }
				}
				else { exchange.getResponseBody().write(bytes); }
			}
		});
		server.start();
	}

	@AfterEach
	void stop() {
		releaseBody.countDown();
		if (server != null) { server.stop(0); }
		if (executor != null) { executor.shutdownNow(); }
	}

	@Test
	void reservationReplayRecoveryAndClosureUsePrivateVerifiedHttps() {
		ExperimentalDelegationIssuer issuer = client("localhost", certificate, Duration.ofSeconds(3));
		status = 201;
		assertThat(issuer.reserve(encounter, "browser-proof").grantId()).isEqualTo(grant);
		status = 200;
		assertThat(issuer.recover(encounter).orElseThrow().playerId()).isEqualTo(player);
		response = metadata("CLOSED");
		issuer.close(grant);
		assertThat(seen).extracting(Seen::method).containsExactly("PUT", "GET", "DELETE");
		assertThat(seen.getFirst().path()).isEqualTo("/auth/realms/game/encounter-delegations/reservations/" + encounter);
		assertThat(Json.MAPPER.readTree(seen.getFirst().body())).isEqualTo(Json.object().put("rulesVersion", "v1.0").put("userToken", "browser-proof"));
		assertThat(seen).allSatisfy(request -> assertThat(request.authorization()).isEqualTo("Basic " +
				Base64.getEncoder().encodeToString(("encounter-service:" + clientSecret).getBytes(StandardCharsets.UTF_8))));
		assertThat(seen.get(1).body()).isEmpty();
	}

	@Test
	void explicitOperationOnlyTokenRequestHasNoCallerSuppliedIdentityOrAudience() {
		response = "{\"access_token\":\"opaque.fixture.token\",\"token_type\":\"Bearer\",\"expires_in\":60}";
		var issuer = client("localhost", certificate, Duration.ofSeconds(3));
		assertThat(issuer.token(grant, "team-snapshot")).isEqualTo("opaque.fixture.token");
		assertThat(Json.MAPPER.readTree(seen.getFirst().body())).isEqualTo(Json.object().put("operation", "team-snapshot"));
		assertThatThrownBy(() -> issuer.token(grant, "arbitrary-scope")).isInstanceOf(IllegalArgumentException.class);
		assertThat(seen).hasSize(1);
	}

	@Test
	void certificateAndHostnameValidationCannotBeBypassed() {
		assertUnavailable(() -> client("localhost", otherCertificate, Duration.ofSeconds(3)).recover(encounter));
		assertUnavailable(() -> client("127.0.0.1", certificate, Duration.ofSeconds(3)).recover(encounter));
		assertThat(seen).isEmpty();
	}

	@Test
	void redirectsDoNotResendCredentials() {
		status = 302;
		redirect = base("localhost").resolve("redirected").toString();
		assertThatThrownBy(() -> client("localhost", certificate, Duration.ofSeconds(3)).recover(encounter))
				.isInstanceOfSatisfying(RemoteCallException.class, error -> assertThat(error.status()).isEqualTo(302));
		assertThat(seen).hasSize(1);
	}

	@Test
	void unavailableAndAbsentReservationsRemainDistinct() {
		var issuer = client("localhost", certificate, Duration.ofSeconds(3));
		status = 404;
		assertThat(issuer.recover(encounter)).isEmpty();
		status = 503;
		assertThatThrownBy(() -> issuer.recover(encounter)).isInstanceOfSatisfying(RemoteCallException.class,
				error -> assertThat(error.retryable()).isTrue());
	}

	@ParameterizedTest
	@ValueSource(strings = {"\"1765800000\"", "1765800000.5", "null", "9223372036854775808"})
	void malformedGrantTimestampsAreRejected(String timestamp) {
		response = metadata("ACTIVE").replace("\"createdAt\":1765800000", "\"createdAt\":" + timestamp);
		assertUnavailable(() -> client("localhost", certificate, Duration.ofSeconds(3)).recover(encounter));
	}

	@Test
	void duplicateAndUnexpectedReceiptFieldsAreRejected() {
		response = metadata("ACTIVE").replace("\"createdAt\":", "\"createdAt\":1,\"createdAt\":");
		assertUnavailable(() -> client("localhost", certificate, Duration.ofSeconds(3)).recover(encounter));
		response = metadata("ACTIVE").replace("\"createdAt\":", "\"userToken\":\"unexpected\",\"createdAt\":");
		assertUnavailable(() -> client("localhost", certificate, Duration.ofSeconds(3)).recover(encounter));
	}

	@Test
	void oversizedAndStalledBodiesAreBounded() {
		response = "{\"padding\":\"" + "x".repeat(40000) + "\"}";
		assertUnavailable(() -> client("localhost", certificate, Duration.ofSeconds(3)).recover(encounter));
		response = metadata("ACTIVE");
		stalled = true;
		long start = System.nanoTime();
		assertUnavailable(() -> client("localhost", certificate, Duration.ofSeconds(1)).recover(encounter));
		assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(3));
	}

	@Test
	void closureMustAcknowledgeTheSameGrantAndClosedState() {
		var issuer = client("localhost", certificate, Duration.ofSeconds(3));
		assertUnavailable(() -> issuer.close(grant));
		response = metadata("CLOSED").replace(grant.toString(), UUID.randomUUID().toString());
		assertUnavailable(() -> issuer.close(grant));
	}

	@Test
	void insecureOriginsAreRejectedBeforeAnyCredentialIsSent() {
		assertThatThrownBy(() -> new ExperimentalDelegationIssuer(URI.create("http://localhost/auth/realms/game/encounter-delegations/"),
				certificate, "encounter-service", secretFile)).isInstanceOf(IllegalArgumentException.class);
		assertThat(seen).isEmpty();
	}

	private ExperimentalDelegationIssuer client(String host, Path trust, Duration timeout) {
		return new ExperimentalDelegationIssuer(base(host), trust, "encounter-service", secretFile, timeout);
	}

	private URI base(String host) {
		return URI.create("https://" + host + ":" + server.getAddress().getPort() + "/auth/realms/game/encounter-delegations/");
	}

	private String metadata(String state) {
		return "{\"grantId\":\"" + grant + "\",\"reservationId\":\"" + encounter + "\",\"playerId\":\"" + player
				+ "\",\"createdAt\":1765800000,\"expiresAt\":1765800300,\"status\":\"" + state + "\"}";
	}

	private static void assertUnavailable(Runnable operation) {
		assertThatThrownBy(operation::run).isInstanceOf(RemoteCallException.class);
	}
}
