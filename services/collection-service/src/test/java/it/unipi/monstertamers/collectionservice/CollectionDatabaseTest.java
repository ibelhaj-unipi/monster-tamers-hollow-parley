package it.unipi.monstertamers.collectionservice;

import static it.unipi.monstertamers.collectionservice.EncounterTestIssuer.ISSUER;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.springframework.test.annotation.DirtiesContext;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;

@ResourceLock(Resources.SYSTEM_PROPERTIES)
@DirtiesContext
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
abstract class CollectionDatabaseTest {
	static EncounterTestIssuer issuer;

	@BeforeAll
	static void startIssuer(@org.junit.jupiter.api.io.TempDir java.nio.file.Path directory) throws Exception {
		issuer = new EncounterTestIssuer(directory);
	}

	@AfterAll
	static void stopIssuer() {
		if (issuer != null) issuer.close();
	}

	static final String POSTGRES_IMAGE =
			"postgres:16.10-alpine3.22@sha256:029660641a0cfc575b14f336ba448fb8a75fd595d42e1fa316b9fb4378742297";
	static final String MIGRATION_USER = "collection_migrator";
	static final String MIGRATION_PASSWORD = "migration-test-password";
	static final String RUNTIME_USER = "collection_runtime";
	static final String RUNTIME_PASSWORD = "runtime-test-password";

	@Container
	static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
			DockerImageName.parse(POSTGRES_IMAGE).asCompatibleSubstituteFor("postgres"))
			.withDatabaseName("collection_db")
			.withUsername("collection_bootstrap")
			.withPassword("bootstrap-test-password")
			.withInitScript("db/init-collection-roles.sql");

	@DynamicPropertySource
	static void configureRuntime(DynamicPropertyRegistry registry) {
		registry.add("COLLECTION_OIDC_ISSUER", () -> ISSUER);
		registry.add("COLLECTION_OIDC_JWK_SET_URI", () -> issuer.jwksUri());
		registry.add("COLLECTION_TEAM_SNAPSHOT_CALLER_AZP", () -> EncounterTestIssuer.CLIENT);
		registry.add("COLLECTION_TEAM_SNAPSHOT_CALLER_SUB", () -> EncounterTestIssuer.SUBJECT);
		registry.add("COLLECTION_RECEIPT_CALLER_AZP", () -> "player-service-test");
		registry.add("COLLECTION_RECEIPT_CALLER_SUB", () -> "service-account-player-test");
		registry.add("COLLECTION_OIDC_AUDIENCE", () -> "collection-service-test");
		registry.add("collection.security.internal-audience", () -> "service-internal-test");
		registry.add("collection.security.starter-caller-azp", () -> "player-service-test");
		registry.add("collection.security.starter-enabled", () -> true);
		registry.add("collection.security.jwks-certificate-sha256", issuer::pin);
		registry.add("collection.player.tls.certificate-sha256", () -> "b".repeat(64));
		registry.add("collection.player.tls.identity-certificate-sha256", () -> "c".repeat(64));
		registry.add("collection.security.starter-caller-sub", () -> "service-account-player-test");
		registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
		registry.add("spring.datasource.username", () -> RUNTIME_USER);
		registry.add("spring.datasource.password", () -> RUNTIME_PASSWORD);
		registry.add("spring.flyway.enabled", () -> "true");
		registry.add("spring.flyway.url", POSTGRES::getJdbcUrl);
		registry.add("spring.flyway.user", () -> MIGRATION_USER);
		registry.add("spring.flyway.password", () -> MIGRATION_PASSWORD);
		registry.add("spring.flyway.default-schema", () -> "collection_service");
		registry.add("spring.flyway.schemas", () -> "collection_service");
		registry.add("spring.flyway.placeholders.runtime-role", () -> RUNTIME_USER);
		registry.add("collection.team.max-teams", () -> 5);
	}
}
