package it.unipi.monstertamers.encounterservice.client;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import org.springframework.stereotype.Component;

import it.unipi.monstertamers.encounterservice.EncounterProperties;

/**
 * Loads player-bound service JWTs for outbound Collection and Player calls. Prefer a per-player token directory
 * ({@code <tokenDirectory>/<playerId>.jwt}) so concurrent players never share one rotating file. A single
 * {@code tokenFile} remains as a fixture/fallback for one-player checks. Production issuance stays an identity
 * concern; this adapter fails closed on missing, oversized or malformed files.
 */
@Component
public class FileServiceCredentials implements ServiceCredentials {

	private static final int MAX_TOKEN_BYTES = 8192;

	private final EncounterProperties properties;

	public FileServiceCredentials(EncounterProperties properties) {
		this.properties = properties;
	}

	@Override
	public String bearer(String target, UUID playerId) {
		if (playerId == null) {
			throw RemoteCallException.unavailable();
		}
		EncounterProperties.Remote remote = COLLECTION.equals(target) ? properties.collection() : properties.player();
		Path token = resolve(remote, playerId);
		try (var input = Files.newInputStream(token)) {
			byte[] bytes = input.readNBytes(MAX_TOKEN_BYTES + 1);
			String value = new String(bytes, StandardCharsets.UTF_8).trim();
			if (bytes.length > MAX_TOKEN_BYTES || value.isEmpty() || value.contains("\r") || value.contains("\n")) {
				throw RemoteCallException.unavailable();
			}
			return value;
		}
		catch (IOException | RuntimeException error) {
			throw RemoteCallException.unavailable();
		}
	}

	static Path resolve(EncounterProperties.Remote remote, UUID playerId) {
		if (remote == null) {
			throw RemoteCallException.unavailable();
		}
		if (remote.tokenDirectory() != null && !remote.tokenDirectory().isBlank()) {
			Path directory = Path.of(remote.tokenDirectory()).toAbsolutePath().normalize();
			Path file = directory.resolve(playerId + ".jwt").normalize();
			if (!file.startsWith(directory)) {
				throw RemoteCallException.unavailable();
			}
			return file;
		}
		if (remote.tokenFile() != null && !remote.tokenFile().isBlank()) {
			return Path.of(remote.tokenFile());
		}
		throw RemoteCallException.unavailable();
	}

}
