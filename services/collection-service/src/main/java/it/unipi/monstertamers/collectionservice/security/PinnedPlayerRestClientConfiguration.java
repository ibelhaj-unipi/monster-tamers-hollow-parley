package it.unipi.monstertamers.collectionservice.security;

import java.net.URI;
import java.net.http.HttpClient;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509ExtendedTrustManager;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

/** Builds the shared, verified HTTPS client used for outbound Player and identity calls. */
@Configuration
public class PinnedPlayerRestClientConfiguration {
	@Bean
	RestClient playerRestClient(
			@Value("${collection.player.profile-uri}") URI playerProfileUri,
			@Value("${collection.player.onboarding-uri}") URI playerOnboardingUri,
			@Value("${collection.player.token-uri}") URI identityTokenUri,
			@Value("${collection.security.starter-enabled:false}") boolean starterEnabled,
			@Value("${collection.player.tls.certificate-sha256:}") String playerCertificatePins,
			@Value("${collection.player.tls.identity-certificate-sha256:}") String identityCertificatePins) {
		validatePins(playerCertificatePins, starterEnabled, "COLLECTION_PLAYER_TLS_CERTIFICATE_SHA256");
		validatePins(identityCertificatePins, starterEnabled, "COLLECTION_IDENTITY_TLS_CERTIFICATE_SHA256");
		return create(playerProfileUri, playerOnboardingUri, identityTokenUri,
				playerCertificatePins, identityCertificatePins);
	}

	static RestClient create(URI profileUri, URI onboardingUri, URI tokenUri,
			String playerPins, String identityPins) {
		Map<String, Set<String>> pinsByHost = new HashMap<>();
		addPins(pinsByHost, profileUri, playerPins);
		addPins(pinsByHost, onboardingUri, playerPins);
		addPins(pinsByHost, tokenUri, identityPins);
		return RestClient.builder().requestFactory(requestFactory(pinsByHost)).build();
	}

	static RestTemplate jwksRestTemplate(URI uri, String configuredPins, boolean starterEnabled) {
		Set<String> pins = validatePins(configuredPins, starterEnabled, "COLLECTION_JWKS_TLS_CERTIFICATE_SHA256");
		String host = httpsHost(uri);
		return new RestTemplate(requestFactory(Map.of(host, pins)));
	}

	private static JdkClientHttpRequestFactory requestFactory(Map<String, Set<String>> pinsByHost) {
		try {
			TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
			factory.init((KeyStore) null);
			X509ExtendedTrustManager platformTrust = Arrays.stream(factory.getTrustManagers())
					.filter(X509ExtendedTrustManager.class::isInstance)
					.map(X509ExtendedTrustManager.class::cast)
					.findFirst().orElseThrow(() -> new IllegalStateException("No extended platform trust manager is available"));
			SSLContext context = SSLContext.getInstance("TLS");
			context.init(null, new TrustManager[] { new LeafPinningTrustManager(platformTrust, pinsByHost) }, new SecureRandom());
			SSLParameters parameters = new SSLParameters();
			parameters.setEndpointIdentificationAlgorithm("HTTPS");
			HttpClient httpClient = HttpClient.newBuilder().sslContext(context).sslParameters(parameters)
					.followRedirects(HttpClient.Redirect.NEVER).connectTimeout(Duration.ofSeconds(5)).build();
			JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
			requestFactory.setReadTimeout(Duration.ofSeconds(10));
			return requestFactory;
		}
		catch (Exception exception) {
			throw new IllegalStateException("Could not configure verified HTTPS client", exception);
		}
	}

	private static void addPins(Map<String, Set<String>> target, URI uri, String configuredPins) {
		Set<String> pins = parsePins(configuredPins);
		String host = httpsHost(uri);
		Set<String> prior = target.putIfAbsent(host, pins);
		if (prior != null && !prior.equals(pins)) {
			throw new IllegalArgumentException("The same HTTPS host cannot have conflicting certificate pins");
		}
	}

	private static String httpsHost(URI uri) {
		if (uri == null || !"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null) {
			throw new IllegalArgumentException("Outbound service URLs must use HTTPS and contain no credentials");
		}
		return uri.getHost().toLowerCase(Locale.ROOT);
	}

	private static Set<String> validatePins(String configuredPins, boolean required, String setting) {
		Set<String> pins;
		try {
			pins = parsePins(configuredPins);
		}
		catch (IllegalArgumentException exception) {
			throw new IllegalArgumentException(setting + " is malformed: " + exception.getMessage(), exception);
		}
		if (required && pins.isEmpty()) {
			throw new IllegalArgumentException(setting + " is required when starter traffic is enabled");
		}
		return pins;
	}

	static Set<String> parsePins(String configuredPins) {
		if (configuredPins == null || configuredPins.isBlank()) return Set.of();
		Set<String> pins = Arrays.stream(configuredPins.split(",", -1))
				.map(String::trim)
				.peek(pin -> {
					if (!pin.matches("(?i)[0-9a-f]{64}")) {
						throw new IllegalArgumentException("TLS certificate pins must be 64 hexadecimal SHA-256 characters");
					}
				})
				.map(pin -> pin.toLowerCase(Locale.ROOT))
				.collect(Collectors.toUnmodifiableSet());
		if (pins.size() > 2) throw new IllegalArgumentException("Configure at most the current and next TLS leaf pins");
		return pins;
	}

	static final class LeafPinningTrustManager extends X509ExtendedTrustManager {
		private final X509ExtendedTrustManager delegate;
		private final Map<String, Set<String>> pinsByHost;

		LeafPinningTrustManager(X509ExtendedTrustManager delegate, Map<String, Set<String>> pinsByHost) {
			this.delegate = delegate;
			this.pinsByHost = Map.copyOf(pinsByHost);
		}

		static void verifyPeerPin(String peerHost, X509Certificate[] chain, Map<String, Set<String>> pinsByHost)
				throws CertificateException {
			if (peerHost == null || chain == null || chain.length == 0) throw new CertificateException("TLS peer identity is unavailable");
			Set<String> pins = pinsByHost.get(peerHost.toLowerCase(Locale.ROOT));
			if (pins == null || pins.isEmpty()) throw new CertificateException("No TLS certificate pin is configured for this host");
			byte[] actualPin;
			try {
				actualPin = java.security.MessageDigest.getInstance("SHA-256").digest(chain[0].getEncoded());
			}
			catch (java.security.GeneralSecurityException exception) {
				throw new CertificateException("Could not verify TLS leaf certificate pin", exception);
			}
			boolean matches = pins.stream().map(HexFormat.of()::parseHex)
					.anyMatch(pin -> java.security.MessageDigest.isEqual(pin, actualPin));
			if (!matches) throw new CertificateException("TLS leaf certificate does not match the configured host pin");
		}

		private void check(X509Certificate[] chain, String authType, String host, SSLSocket socket) throws CertificateException {
			if (socket == null) delegate.checkServerTrusted(chain, authType);
			else delegate.checkServerTrusted(chain, authType, socket);
			verifyPeerPin(host, chain, pinsByHost);
		}

		private void check(X509Certificate[] chain, String authType, String host, SSLEngine engine) throws CertificateException {
			if (engine == null) delegate.checkServerTrusted(chain, authType);
			else delegate.checkServerTrusted(chain, authType, engine);
			verifyPeerPin(host, chain, pinsByHost);
		}

		@Override public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException { delegate.checkClientTrusted(chain, authType); }
		@Override public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException { check(chain, authType, null, (SSLSocket) null); }
		@Override public X509Certificate[] getAcceptedIssuers() { return delegate.getAcceptedIssuers(); }
		@Override public void checkClientTrusted(X509Certificate[] chain, String authType, java.net.Socket socket) throws CertificateException {
			delegate.checkClientTrusted(chain, authType, socket);
		}
		@Override public void checkServerTrusted(X509Certificate[] chain, String authType, java.net.Socket socket) throws CertificateException {
			String host = socket instanceof SSLSocket sslSocket && sslSocket.getHandshakeSession() != null
					? sslSocket.getHandshakeSession().getPeerHost() : null;
			check(chain, authType, host, socket instanceof SSLSocket sslSocket ? sslSocket : null);
		}
		@Override public void checkClientTrusted(X509Certificate[] chain, String authType, SSLEngine engine) throws CertificateException {
			delegate.checkClientTrusted(chain, authType, engine);
		}
		@Override public void checkServerTrusted(X509Certificate[] chain, String authType, SSLEngine engine) throws CertificateException {
			check(chain, authType, engine == null ? null : engine.getPeerHost(), engine);
		}
	}
}
