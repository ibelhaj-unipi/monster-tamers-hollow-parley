package it.unipi.monstertamers.collectionservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import it.unipi.monstertamers.collectionservice.collection.OnboardingSource;
import it.unipi.monstertamers.collectionservice.collection.OnboardingSourceClient;
import it.unipi.monstertamers.collectionservice.security.PlayerIdentityResolver;
import it.unipi.monstertamers.collectionservice.security.TlsFixture;
import tools.jackson.databind.json.JsonMapper;

/** Explicitly run with -Dtest=CollectionCliIT. Only the two outbound Player calls are stubbed. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "server.address=127.0.0.1")
@ActiveProfiles("pkcs12")
class CollectionCliIT extends CollectionDatabaseTest {
	private static final Path ROOT = Path.of("../../docs/tests/collection-service").toAbsolutePath().normalize();
	private static final String PASSWORD = UUID.randomUUID().toString();
	private static final String POLICY = "74b5c2155886f520e9dd24b5ae1dba9681386d521d46425f961a0ebfc5d7c586";
	private static Path keystore;
	private static Path certificate;

	@MockitoBean PlayerIdentityResolver identities;
	@MockitoBean OnboardingSourceClient onboarding;
	@Value("${local.server.port}") int port;

	@BeforeAll
	static void serverKeys(@TempDir Path temp) throws Exception {
		var fixture = TlsFixture.create(temp, "collection", PASSWORD);
		keystore = temp.resolve("collection.p12");
		certificate = Files.writeString(temp.resolve("collection.pem"), "-----BEGIN CERTIFICATE-----\n"
				+ Base64.getMimeEncoder().encodeToString(fixture.certificate().getEncoded())
				+ "\n-----END CERTIFICATE-----\n");
	}

	@DynamicPropertySource
	static void configureServer(DynamicPropertyRegistry registry) {
		registry.add("server.ssl.key-store", () -> keystore.toUri().toString());
		registry.add("server.ssl.key-store-password", () -> PASSWORD);
	}

	@ParameterizedTest
	@ValueSource(strings = {"bruno", "newman"})
	void runCollection(String runner, @TempDir Path temp) throws Exception {
		String modules = System.getenv("COLLECTION_CLI_NODE_MODULES");
		assertThat(modules).as("Set COLLECTION_CLI_NODE_MODULES to the CLI node_modules directory").isNotBlank();
		Path packages = Path.of(modules).toAbsolutePath();
		var vars = credentials();
		ProcessBuilder command;
		if (runner.equals("bruno")) {
			String environment = Files.readString(ROOT.resolve("bruno/environments/example.bru"));
			for (var entry : vars.entrySet()) {
				environment = environment.replaceFirst("(?m)^  " + entry.getKey() + ":.*$",
						"  " + entry.getKey() + ": " + entry.getValue());
			}
			Path file = Files.writeString(temp.resolve("local.bru"), environment);
			command = new ProcessBuilder("node", packages.resolve("@usebruno/cli/bin/bru.js").toString(),
					"run", "--env-file", file.toString(), "--cacert", certificate.toString())
					.directory(ROOT.resolve("bruno").toFile());
		} else {
			var values = vars.entrySet().stream().map(e ->
					Map.of("key", e.getKey(), "value", e.getValue(), "enabled", true)).toList();
			Path file = temp.resolve("local.json");
			JsonMapper.builder().build().writeValue(file.toFile(), Map.of("name", "disposable", "values", values));
			command = new ProcessBuilder("node", packages.resolve("newman/bin/newman.js").toString(),
					"run", "collection-service.postman_collection.json", "-e", file.toString(),
					"--ssl-extra-ca-certs", certificate.toString()).directory(ROOT.toFile());
		}
		command.environment().put("NO_PROXY", "127.0.0.1,localhost");
		command.environment().remove("NODE_TLS_REJECT_UNAUTHORIZED");
		Path output = temp.resolve("cli.log");
		var process = command.redirectErrorStream(true).redirectOutput(output.toFile()).start();
		try {
			assertThat(process.waitFor(90, TimeUnit.SECONDS)).as(runner + " completed").isTrue();
			System.out.println(Files.readString(output).replaceAll("eyJ[A-Za-z0-9._-]+", "[redacted]"));
			assertThat(process.exitValue()).as(runner + " assertions").isZero();
		} finally {
			if (process.isAlive()) process.destroyForcibly();
		}
	}

	private Map<String, String> credentials() throws Exception {
		UUID a = UUID.randomUUID(), b = UUID.randomUUID(), grant = UUID.randomUUID();
		when(identities.resolve(any())).thenAnswer(call -> {
			String subject = call.<Jwt>getArgument(0).getSubject();
			return switch (subject) {
				case "alice" -> a;
				case "bob" -> b;
				default -> throw new AssertionError("Unexpected caller");
			};
		});
		when(onboarding.read(a)).thenReturn(new OnboardingSource(a, grant, "v1.0", POLICY, true, true));
		var vars = new LinkedHashMap<String, String>();
		String base = "https://127.0.0.1:" + port;
		var browser = List.of("collection-service-test", "player-service-test");
		vars.put("public_url", base);
		vars.put("direct_url", base);
		vars.put("player_id", a.toString());
		vars.put("grant_id", grant.toString());
		vars.put("encounter_id", UUID.randomUUID().toString());
		vars.put("player_a_token", issuer.bearer("web", "alice", browser, "openid"));
		vars.put("player_b_token", issuer.bearer("web", "bob", browser, "openid"));
		vars.put("starter_token", issuer.bearer("player-service-test", "service-account-player-test",
				EncounterTestIssuer.AUDIENCES, "collection:starter-grant:write"));
		vars.put("service_token", issuer.acting(EncounterTestIssuer.READ + " " + EncounterTestIssuer.WRITE
				+ " collection:capture:write", a));
		vars.put("receipt_token", issuer.bearer("player-service-test", "service-account-player-test",
				EncounterTestIssuer.AUDIENCES, "collection:capture:read"));
		vars.replaceAll((key, value) -> value.replaceFirst("^Bearer ", ""));
		return vars;
	}
}
