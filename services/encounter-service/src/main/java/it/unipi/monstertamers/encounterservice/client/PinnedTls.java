package it.unipi.monstertamers.encounterservice.client;

import java.io.IOException;
import java.net.http.HttpClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.Arrays;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509ExtendedTrustManager;

/** HTTP client trusting exactly one configured service certificate (plus normal path validation). */
final class PinnedTls {

	private PinnedTls() {
	}

	static HttpClient create(Path certificate) {
		try {
			X509Certificate pin;
			try (var input = Files.newInputStream(certificate)) {
				var certificates = CertificateFactory.getInstance("X.509").generateCertificates(input);
				if (certificates.size() != 1) {
					throw new IllegalArgumentException("Expected exactly one pinned service certificate");
				}
				pin = (X509Certificate) certificates.iterator().next();
			}
			pin.checkValidity();
			var store = KeyStore.getInstance(KeyStore.getDefaultType());
			store.load(null, null);
			store.setCertificateEntry("service", pin);
			var factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
			factory.init(store);
			var delegate = (X509ExtendedTrustManager) factory.getTrustManagers()[0];
			var tls = SSLContext.getInstance("TLS");
			tls.init(null, new TrustManager[] { new PinnedTrust(delegate, pin) }, null);
			return HttpClient.newBuilder()
				.sslContext(tls)
				.connectTimeout(Duration.ofSeconds(5))
				.followRedirects(HttpClient.Redirect.NEVER)
				.build();
		}
		catch (GeneralSecurityException | IOException error) {
			throw new IllegalArgumentException("Service certificate configuration is invalid", error);
		}
	}

	private static final class PinnedTrust extends X509ExtendedTrustManager {

		private final X509ExtendedTrustManager delegate;
		private final X509Certificate pin;

		PinnedTrust(X509ExtendedTrustManager delegate, X509Certificate pin) {
			this.delegate = delegate;
			this.pin = pin;
		}

		private void check(X509Certificate[] chain) throws CertificateException {
			if (chain == null || chain.length == 0 || !Arrays.equals(chain[0].getEncoded(), pin.getEncoded())) {
				throw new CertificateException("Pinned service certificate mismatch");
			}
			chain[0].checkValidity();
		}

		@Override
		public void checkServerTrusted(X509Certificate[] chain, String type) throws CertificateException {
			check(chain);
			delegate.checkServerTrusted(chain, type);
		}

		@Override
		public void checkServerTrusted(X509Certificate[] chain, String type, java.net.Socket socket)
				throws CertificateException {
			check(chain);
			delegate.checkServerTrusted(chain, type, socket);
		}

		@Override
		public void checkServerTrusted(X509Certificate[] chain, String type, SSLEngine engine)
				throws CertificateException {
			check(chain);
			delegate.checkServerTrusted(chain, type, engine);
		}

		@Override
		public void checkClientTrusted(X509Certificate[] chain, String type) throws CertificateException {
			delegate.checkClientTrusted(chain, type);
		}

		@Override
		public void checkClientTrusted(X509Certificate[] chain, String type, java.net.Socket socket)
				throws CertificateException {
			delegate.checkClientTrusted(chain, type, socket);
		}

		@Override
		public void checkClientTrusted(X509Certificate[] chain, String type, SSLEngine engine)
				throws CertificateException {
			delegate.checkClientTrusted(chain, type, engine);
		}

		@Override
		public X509Certificate[] getAcceptedIssuers() {
			return delegate.getAcceptedIssuers();
		}

	}

}
