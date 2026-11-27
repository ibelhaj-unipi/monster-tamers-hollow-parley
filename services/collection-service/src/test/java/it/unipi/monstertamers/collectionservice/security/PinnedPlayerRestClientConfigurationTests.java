package it.unipi.monstertamers.collectionservice.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.security.MessageDigest;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HexFormat;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

class PinnedPlayerRestClientConfigurationTests {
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
