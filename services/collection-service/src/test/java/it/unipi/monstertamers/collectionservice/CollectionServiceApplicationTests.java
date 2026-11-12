package it.unipi.monstertamers.collectionservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import it.unipi.monstertamers.collectionservice.config.CatalogueLimits;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class CollectionServiceApplicationTests {

	private static final String POSTGRES_IMAGE =
			"postgres:16.10-alpine3.22@sha256:029660641a0cfc575b14f336ba448fb8a75fd595d42e1fa316b9fb4378742297";

	@Container
	static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
			DockerImageName.parse(POSTGRES_IMAGE).asCompatibleSubstituteFor("postgres"));

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private CatalogueLimits catalogueLimits;

	@DynamicPropertySource
	static void configureRuntime(DynamicPropertyRegistry registry) {
		registry.add("COLLECTION_OIDC_ISSUER", () -> "https://identity.example.test/collection-service-test");
		registry.add("COLLECTION_OIDC_JWK_SET_URI", () -> "https://identity.example.test/jwks");
		registry.add("COLLECTION_OIDC_AUDIENCE", () -> "collection-service-test");
		registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
		registry.add("spring.datasource.username", POSTGRES::getUsername);
		registry.add("spring.datasource.password", POSTGRES::getPassword);
	}

	@Test
	void applicationContextStartsAndHealthIsPublic() throws Exception {
		assertThat(catalogueLimits.maxLimit()).isEqualTo(100);
		mockMvc.perform(get("/api/v1/health"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("UP"));
	}

}
