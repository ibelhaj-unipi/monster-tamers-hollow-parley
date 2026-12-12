package it.unipi.monstertamers.collectionservice;

import java.io.IOException;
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
import com.sun.net.httpserver.HttpServer;

/** Publishes a disposable public key so requests exercise the actual resource server. */
final class EncounterTestIssuer implements AutoCloseable {
	static final String ISSUER = "https://identity.example.test/collection-service-test";
	static final String READ = "collection:team-snapshot:read";
	static final String WRITE = "collection:monster-grant:write";
	static final String CLIENT = "encounter-service";
	static final String SUBJECT = "service-account-encounter";
	static final List<String> AUDIENCES = List.of("collection-service-test", "service-internal-test");

	private final HttpServer server;
	private final RSAKey key;

	EncounterTestIssuer() throws IOException, JOSEException {
		key = new RSAKeyGenerator(2048).keyID("test").generate();
		byte[] jwks = new JWKSet(key.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/jwks", exchange -> {
			try (exchange) {
				exchange.getResponseHeaders().set("Content-Type", "application/json");
				exchange.sendResponseHeaders(200, jwks.length);
				exchange.getResponseBody().write(jwks);
			}
		});
		server.start();
	}

	String jwksUri() {
		return "http://127.0.0.1:" + server.getAddress().getPort() + "/jwks";
	}

	String encounter(String scope) throws JOSEException {
		return bearer(CLIENT, SUBJECT, AUDIENCES, scope);
	}

	String bearer(String client, String subject, List<String> audiences, String scope) throws JOSEException {
		Instant now = Instant.now();
		var claims = new JWTClaimsSet.Builder().issuer(ISSUER).audience(audiences).subject(subject)
				.claim("azp", client).claim("scope", scope)
				.issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(120))).build();
		var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(), claims);
		jwt.sign(new RSASSASigner(key));
		return "Bearer " + jwt.serialize();
	}

	@Override
	public void close() {
		server.stop(0);
	}
}
