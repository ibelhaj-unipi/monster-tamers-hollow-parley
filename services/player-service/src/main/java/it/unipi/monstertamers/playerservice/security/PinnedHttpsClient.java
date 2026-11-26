package it.unipi.monstertamers.playerservice.security;

import java.io.IOException;
import java.net.http.HttpClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.Arrays;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509ExtendedTrustManager;

public final class PinnedHttpsClient {
    private PinnedHttpsClient() {}

    public static HttpClient create(Path certificate) {
        try {
            X509Certificate pin;
            try (var input = Files.newInputStream(certificate)) {
                var certificates = CertificateFactory.getInstance("X.509").generateCertificates(input);
                if (certificates.size() != 1) {
                    throw new IllegalArgumentException("Expected one Collection certificate");
                }
                pin = (X509Certificate) certificates.iterator().next();
            }
            pin.checkValidity();
            var store = KeyStore.getInstance(KeyStore.getDefaultType());
            store.load(null, null);
            store.setCertificateEntry("collection", pin);
            var factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            factory.init(store);
            var delegate = (X509ExtendedTrustManager) factory.getTrustManagers()[0];
            var tls = SSLContext.getInstance("TLS");
            tls.init(null, new javax.net.ssl.TrustManager[]{new PinnedTrust(delegate, pin)}, null);
            return HttpClient.newBuilder().sslContext(tls).connectTimeout(Duration.ofSeconds(5))
                    .followRedirects(HttpClient.Redirect.NEVER).build();
        } catch (GeneralSecurityException | IOException error) {
            throw new IllegalArgumentException("Collection certificate configuration is invalid", error);
        }
    }

    private static final class PinnedTrust extends X509ExtendedTrustManager {
        private final X509ExtendedTrustManager delegate;
        private final X509Certificate pin;
        PinnedTrust(X509ExtendedTrustManager delegate,X509Certificate pin){this.delegate=delegate;this.pin=pin;}
        private void check(X509Certificate[] chain) throws java.security.cert.CertificateException {
            if(chain==null || chain.length==0 || !Arrays.equals(chain[0].getEncoded(),pin.getEncoded()))
                throw new java.security.cert.CertificateException("Collection pin mismatch");
            chain[0].checkValidity();
        }
        @Override public void checkServerTrusted(X509Certificate[] c,String a) throws java.security.cert.CertificateException {check(c);delegate.checkServerTrusted(c,a);}
        @Override public void checkServerTrusted(X509Certificate[] c,String a,java.net.Socket s) throws java.security.cert.CertificateException {check(c);delegate.checkServerTrusted(c,a,s);}
        @Override public void checkServerTrusted(X509Certificate[] c,String a,javax.net.ssl.SSLEngine e) throws java.security.cert.CertificateException {check(c);delegate.checkServerTrusted(c,a,e);}
        @Override public void checkClientTrusted(X509Certificate[] c,String a) throws java.security.cert.CertificateException {delegate.checkClientTrusted(c,a);}
        @Override public void checkClientTrusted(X509Certificate[] c,String a,java.net.Socket s) throws java.security.cert.CertificateException {delegate.checkClientTrusted(c,a,s);}
        @Override public void checkClientTrusted(X509Certificate[] c,String a,javax.net.ssl.SSLEngine e) throws java.security.cert.CertificateException {delegate.checkClientTrusted(c,a,e);}
        @Override public X509Certificate[] getAcceptedIssuers(){return delegate.getAcceptedIssuers();}
    }
}
