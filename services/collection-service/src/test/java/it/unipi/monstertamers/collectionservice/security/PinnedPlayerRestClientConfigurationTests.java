package it.unipi.monstertamers.collectionservice.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.security.MessageDigest;
import java.net.URI;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HexFormat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.oauth2.jwt.Jwt;

class PinnedPlayerRestClientConfigurationTests {
	private static final String CURRENT = "a".repeat(64);
	private static final String NEXT = "b".repeat(64);
	private static final URI JWKS = URI.create("https://identity.example.test/jwks");
	private final ApplicationContextRunner playerContext = new ApplicationContextRunner()
			.withUserConfiguration(PinnedPlayerRestClientConfiguration.class)
			.withPropertyValues("collection.security.starter-enabled=true",
					"collection.player.profile-uri=https://player.example.test/profile",
					"collection.player.onboarding-uri=https://player.example.test/onboarding",
					"collection.player.token-uri=https://identity.example.test/token");

	@Test
	void enabledStarterValidatesPlayerAndTokenPinsOnStartup() {
		playerContext.withPropertyValues("collection.player.tls.certificate-sha256=" + CURRENT,
				"collection.player.tls.identity-certificate-sha256=" + NEXT)
				.run(context -> assertThat(context).hasBean("playerRestClient"));
		playerContext.withPropertyValues("collection.player.tls.identity-certificate-sha256=" + NEXT)
				.run(context -> assertThat(context.getStartupFailure())
						.hasRootCauseMessage("COLLECTION_PLAYER_TLS_CERTIFICATE_SHA256 is required when starter traffic is enabled"));
		playerContext.withPropertyValues("collection.player.tls.certificate-sha256=" + CURRENT,
				"collection.player.tls.identity-certificate-sha256=invalid")
				.run(context -> assertThat(context.getStartupFailure())
						.hasStackTraceContaining("COLLECTION_IDENTITY_TLS_CERTIFICATE_SHA256 is malformed"));
	}

	@Test
	void requiresValidJwksPinsWhenBuildingTheEnabledDecoder() {
		var security = new SecurityConfiguration();
		var clock = java.time.Clock.systemUTC();
		assertThat(security.collectionJwtDecoder(JWKS.toString(), "https://identity.example.test",
				"collection", true, CURRENT + "," + NEXT, clock)).isNotNull();
		assertThatThrownBy(() -> security.collectionJwtDecoder(JWKS.toString(), "https://identity.example.test",
				"collection", true, "", clock))
				.hasMessageContaining("COLLECTION_JWKS_TLS_CERTIFICATE_SHA256 is required");
		assertThatThrownBy(() -> security.collectionJwtDecoder(JWKS.toString(), "https://identity.example.test",
				"collection", true, "bad", clock))
				.hasMessageContaining("COLLECTION_JWKS_TLS_CERTIFICATE_SHA256 is malformed");
	}

	@Test
	void jwksOverlapAcceptsBothLeavesAndRetirementRejectsTheOldLeaf() throws Exception {
		byte[] current = { 1 };
		byte[] next = { 2 };
		var digest = MessageDigest.getInstance("SHA-256");
		var hex = HexFormat.of();
		String currentPin = hex.formatHex(digest.digest(current));
		String nextPin = hex.formatHex(digest.digest(next));
		var currentLeaf = mock(X509Certificate.class);
		var nextLeaf = mock(X509Certificate.class);
		when(currentLeaf.getEncoded()).thenReturn(current);
		when(nextLeaf.getEncoded()).thenReturn(next);
		String host = JWKS.getHost();
		var overlap = Map.of(host, PinnedPlayerRestClientConfiguration.parsePins(currentPin + "," + nextPin));
		var rotated = Map.of(host, PinnedPlayerRestClientConfiguration.parsePins(nextPin));
		PinnedPlayerRestClientConfiguration.LeafPinningTrustManager.verifyPeerPin(host,
				new X509Certificate[] { currentLeaf }, overlap);
		PinnedPlayerRestClientConfiguration.LeafPinningTrustManager.verifyPeerPin(host,
				new X509Certificate[] { nextLeaf }, overlap);
		PinnedPlayerRestClientConfiguration.LeafPinningTrustManager.verifyPeerPin(host,
				new X509Certificate[] { nextLeaf }, rotated);
		assertThatThrownBy(() -> PinnedPlayerRestClientConfiguration.LeafPinningTrustManager.verifyPeerPin(host,
				new X509Certificate[] { currentLeaf }, rotated)).isInstanceOf(CertificateException.class);
	}

	@Test
	void matchingHostAndLeafPinAreAccepted() throws Exception {
		byte[] certificateBytes = { 1, 2, 3, 4 };
		String pin = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(certificateBytes));
		X509Certificate certificate = mock(X509Certificate.class);
		when(certificate.getEncoded()).thenReturn(certificateBytes);

		PinnedPlayerRestClientConfiguration.LeafPinningTrustManager.verifyPeerPin("player-service",
				new X509Certificate[] { certificate }, Map.of("player-service", Set.of(pin)));
	}

	@Test
	void alternateLeafAndRetiredHostPinAreRejected() throws Exception {
		byte[] certificateBytes = { 4, 3, 2, 1 };
		String differentPin = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(new byte[] { 1, 2, 3, 4 }));
		X509Certificate certificate = mock(X509Certificate.class);
		when(certificate.getEncoded()).thenReturn(certificateBytes);

		assertThatThrownBy(() -> PinnedPlayerRestClientConfiguration.LeafPinningTrustManager.verifyPeerPin(
				"player-service", new X509Certificate[] { certificate }, Map.of("player-service", Set.of(differentPin))))
				.isInstanceOf(CertificateException.class)
				.hasMessageContaining("does not match");
		assertThatThrownBy(() -> PinnedPlayerRestClientConfiguration.LeafPinningTrustManager.verifyPeerPin(
				"player-service", new X509Certificate[] { certificate }, Map.of("player-service", Set.of())))
				.isInstanceOf(CertificateException.class)
				.hasMessageContaining("No TLS certificate pin");
	}

	@Test
	void pinParsingRejectsMalformedAndAllowsExplicitRotationSet() {
		assertThat(PinnedPlayerRestClientConfiguration.parsePins("A".repeat(64) + ", " + "b".repeat(64)))
				.containsExactlyInAnyOrder("a".repeat(64), "b".repeat(64));
		assertThatThrownBy(() -> PinnedPlayerRestClientConfiguration.parsePins("not-a-sha256-pin"))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void starterGrantAuthorizationAcceptsOnlyItsExactScope() {
		assertThat(SecurityConfiguration.hasExactStarterScope(tokenWithScope("collection:starter-grant:write"))).isTrue();
		assertThat(SecurityConfiguration.hasExactStarterScope(tokenWithScope("collection:starter-grant:write player:profile:read"))).isFalse();
		assertThat(SecurityConfiguration.hasExactStarterScope(tokenWithScope(List.of("collection:starter-grant:write")))).isTrue();
		assertThat(SecurityConfiguration.hasExactStarterScope(tokenWithScope(List.of("collection:starter-grant:write", "player:profile:read")))).isFalse();
	}

	private static Jwt tokenWithScope(Object scope) {
		return Jwt.withTokenValue("test-token").header("alg", "none").subject("collection-service")
				.issuedAt(Instant.parse("2026-01-01T00:00:00Z")).expiresAt(Instant.parse("2026-01-01T00:05:00Z"))
				.claim("scope", scope).build();
	}
}
