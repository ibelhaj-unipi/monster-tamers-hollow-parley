package it.unipi.monstertamers.collectionservice.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.jwt.JwtDecoder;

import it.unipi.monstertamers.collectionservice.api.ApiErrorWriter;

class StarterTlsEnvironmentTests {
	private static final String JWKS_PIN = "a".repeat(64);
	private static final Map<String, Object> OIDC_ENV = Map.of(
			"COLLECTION_OIDC_ISSUER", "https://identity.example.test/realm",
			"COLLECTION_OIDC_JWK_SET_URI", "https://identity.example.test/jwks",
			"COLLECTION_OIDC_AUDIENCE", "collection-test");
	private static final Map<String, Object> STARTER_ENV = Map.of(
			"COLLECTION_STARTER_ENABLED", "true",
			"COLLECTION_PLAYER_TLS_CERTIFICATE_SHA256", "b".repeat(64),
			"COLLECTION_IDENTITY_TLS_CERTIFICATE_SHA256", "c".repeat(64));

	@Test
	void startsWithStarterTrafficDisabledByDefault() {
		context(Map.of()).run(context -> {
			assertThat(context).hasSingleBean(JwtDecoder.class);
			assertThat(context.getEnvironment().getProperty("collection.security.starter-enabled", Boolean.class))
					.isFalse();
		});
	}

	@Test
	void startsWithStarterTrafficEnabledAndAllDocumentedPins() {
		var env = new HashMap<>(STARTER_ENV);
		env.put("COLLECTION_JWKS_TLS_CERTIFICATE_SHA256", JWKS_PIN);
		context(env).run(context -> {
			assertThat(context).hasSingleBean(JwtDecoder.class).hasBean("playerRestClient");
			assertThat(context.getEnvironment().getProperty("collection.security.starter-enabled", Boolean.class))
					.isTrue();
			assertThat(context.getEnvironment().getProperty("collection.security.jwks-certificate-sha256"))
					.isEqualTo(JWKS_PIN);
		});
	}

	@Test
	void failsStartupWhenStarterTrafficIsEnabledAndTheJwksPinIsMissing() {
		context(STARTER_ENV).run(context -> assertThat(context.getStartupFailure())
				.hasRootCauseMessage("COLLECTION_JWKS_TLS_CERTIFICATE_SHA256 is required when starter traffic is enabled"));
	}

	@Test
	void failsStartupWhenTheJwksEnvironmentPinIsMalformed() {
		var env = new HashMap<>(STARTER_ENV);
		env.put("COLLECTION_JWKS_TLS_CERTIFICATE_SHA256", "invalid");
		context(env).run(context -> assertThat(context.getStartupFailure())
				.hasStackTraceContaining("COLLECTION_JWKS_TLS_CERTIFICATE_SHA256 is malformed"));
	}

	private static WebApplicationContextRunner context(Map<String, Object> overrides) {
		var env = new HashMap<>(OIDC_ENV);
		env.putAll(overrides);
		String source = StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME;
		return new WebApplicationContextRunner()
				.withInitializer(context -> {
					context.getEnvironment().getPropertySources().replace(source,
							new SystemEnvironmentPropertySource(source, env));
					new ConfigDataApplicationContextInitializer().initialize(context);
				})
				.withUserConfiguration(WebSecurity.class, SecurityConfiguration.class,
						PinnedPlayerRestClientConfiguration.class, ApiErrorWriter.class);
	}

	@Configuration(proxyBeanMethods = false)
	@EnableWebSecurity
	static class WebSecurity { }
}
