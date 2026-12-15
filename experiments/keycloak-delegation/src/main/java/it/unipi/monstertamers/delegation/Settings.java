package it.unipi.monstertamers.delegation;

import java.net.URI;
import java.net.http.HttpClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.time.Duration;
import java.util.Map;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

record Settings(boolean enabled, String issuer, String clientId, URI playerOrigin, long lifetime, HttpClient http) {
    static Settings load(Map<String, String> env) {
        if (!"true".equals(env.get("MT_DELEGATION_ENABLED"))) return new Settings(false, null, null, null, 0, null);
        try {
            String issuer = env.get("MT_DELEGATION_ISSUER");
            URI issuerUri = URI.create(issuer);
            URI origin = URI.create(env.get("MT_DELEGATION_PLAYER_ORIGIN"));
            if (!"https".equals(issuerUri.getScheme()) || issuerUri.getHost() == null || issuerUri.getUserInfo() != null
                    || issuerUri.getQuery() != null || issuerUri.getFragment() != null || issuer.length() > 2048 || issuer.endsWith("/")
                    || !"https".equals(origin.getScheme()) || origin.getHost() == null
                    || origin.getUserInfo() != null || origin.getQuery() != null || origin.getFragment() != null
                    || !(origin.getPath().isEmpty() || origin.getPath().equals("/"))) throw new IllegalArgumentException();
            long lifetime = Long.parseLong(env.getOrDefault("MT_DELEGATION_SECONDS", "300"));
            if (lifetime < 1 || lifetime > 3600) throw new IllegalArgumentException();
            KeyStore trust = KeyStore.getInstance("PKCS12"); trust.load(null, null);
            try (var in = Files.newInputStream(Path.of(env.get("MT_DELEGATION_PLAYER_CERTIFICATE")))) {
                trust.setCertificateEntry("player", CertificateFactory.getInstance("X.509").generateCertificate(in));
            }
            var managers = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()); managers.init(trust);
            SSLContext tls = SSLContext.getInstance("TLS"); tls.init(null, managers.getTrustManagers(), null);
            HttpClient http = HttpClient.newBuilder().sslContext(tls).connectTimeout(Duration.ofSeconds(3))
                    .followRedirects(HttpClient.Redirect.NEVER).build();
            return new Settings(true, issuer, env.getOrDefault("MT_DELEGATION_CLIENT_ID", "encounter-service"), origin, lifetime, http);
        } catch (java.security.GeneralSecurityException | java.io.IOException | RuntimeException failure) { throw new IllegalArgumentException("Invalid delegation proof configuration"); }
    }
}
