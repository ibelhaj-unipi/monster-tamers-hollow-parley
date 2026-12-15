package it.unipi.monstertamers.collectionservice;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.util.UUID;
import it.unipi.monstertamers.collectionservice.security.TlsFixture;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpsServer;
import com.sun.net.httpserver.HttpsConfigurator;

/** Publishes a disposable public key so requests exercise the actual resource server. */
final class EncounterTestIssuer implements AutoCloseable {
	static final String ISSUER = "https://identity.example.test/collection-service-test";
	static final String READ = "collection:team-snapshot:read";
	static final String WRITE = "collection:monster-grant:write";
	static final String CLIENT = "encounter-service";
	static final String SUBJECT = "service-account-encounter";
	static final List<String> AUDIENCES = List.of("collection-service-test", "service-internal-test");

	private final HttpsServer server;
	private final TlsFixture tls;
	private final String oldTrustStore;
	private final String oldPassword;
	private final String oldType;
	private final RSAKey key;

	EncounterTestIssuer(Path temporary) throws Exception {
		String password = UUID.randomUUID().toString();
		tls = TlsFixture.create(temporary, "issuer", password);
		var anchors = KeyStore.getInstance("PKCS12");
		anchors.load(null, null);
		anchors.setCertificateEntry("issuer", tls.certificate());
		Path store = temporary.resolve("trust.p12");
		try (var out = Files.newOutputStream(store)) {
			anchors.store(out, password.toCharArray());
		}
		key = new RSAKeyGenerator(2048).keyID("test").generate();
		byte[] jwks = new JWKSet(key.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
		server = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.setHttpsConfigurator(new HttpsConfigurator(tls.context()));
		server.createContext("/jwks", exchange -> {
			try (exchange) {
				exchange.getResponseHeaders().set("Content-Type", "application/json");
				exchange.sendResponseHeaders(200, jwks.length);
				exchange.getResponseBody().write(jwks);
			}
		});
		server.start();
		oldTrustStore = System.setProperty("javax.net.ssl.trustStore", store.toString());
		oldPassword = System.setProperty("javax.net.ssl.trustStorePassword", password);
		oldType = System.setProperty("javax.net.ssl.trustStoreType", "PKCS12");
	}

	String pin() {
		return tls.pin();
	}

	String jwksUri() {
		return "https://127.0.0.1:" + server.getAddress().getPort() + "/jwks";
	}

	String encounter(String scope) throws JOSEException {
		return bearer(CLIENT, SUBJECT, AUDIENCES, scope);
	}

	String bearer(String client, String subject, List<String> audiences, String scope) throws JOSEException {
		return bearer(client, subject, audiences, scope, null);
	}

	String acting(String scope, UUID player) throws JOSEException {
		return bearer(CLIENT, SUBJECT, AUDIENCES, scope, player);
	}

	private String bearer(String client, String subject, List<String> audiences, String scope, UUID player) throws JOSEException {
		Instant now = Instant.now();
		var builder = new JWTClaimsSet.Builder();
		if (player != null) builder.claim("player_id", player.toString());
		var claims = builder.issuer(ISSUER).audience(audiences).subject(subject)
				.claim("azp", client).claim("scope", scope)
				.issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(120))).build();
		var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(), claims);
		jwt.sign(new RSASSASigner(key));
		return "Bearer " + jwt.serialize();
	}

	@Override
	public void close() {
		server.stop(0);
		restore("javax.net.ssl.trustStore", oldTrustStore);
		restore("javax.net.ssl.trustStorePassword", oldPassword);
		restore("javax.net.ssl.trustStoreType", oldType);
	}

	private static void restore(String name, String oldValue) {
		if (oldValue == null) System.clearProperty(name);
		else System.setProperty(name, oldValue);
	}
}
