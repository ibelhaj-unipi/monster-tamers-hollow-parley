package it.unipi.monstertamers.collectionservice.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.Certificate;
import java.util.HexFormat;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;

public record TlsFixture(SSLContext context, Certificate certificate, String pin) {
	public static TlsFixture create(Path temporary, String name, String password) throws Exception {
		Path store = temporary.resolve(name + ".p12");
		Path log = temporary.resolve(name + ".log");
		var process = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "keytool").toString(),
				"-genkeypair", "-alias", name, "-keyalg", "RSA", "-keysize", "2048", "-validity", "2",
				"-dname", "CN=localhost", "-ext", "SAN=ip:127.0.0.1", "-storetype", "PKCS12",
				"-keystore", store.toString(), "-storepass", password)
				.redirectErrorStream(true).redirectOutput(log.toFile()).start();
		try {
			assertThat(process.waitFor(30, TimeUnit.SECONDS)).as("keytool finished").isTrue();
			assertThat(process.exitValue()).as("keytool output: %s", Files.readString(log)).isZero();
		}
		finally {
			if (process.isAlive()) process.destroyForcibly();
		}
		KeyStore keys = KeyStore.getInstance("PKCS12");
		try (var input = Files.newInputStream(store)) {
			keys.load(input, password.toCharArray());
		}
		var managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
		managers.init(keys, password.toCharArray());
		var context = SSLContext.getInstance("TLS");
		context.init(managers.getKeyManagers(), null, null);
		Certificate certificate = keys.getCertificate(name);
		String pin = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(certificate.getEncoded()));
		return new TlsFixture(context, certificate, pin);
	}
}
