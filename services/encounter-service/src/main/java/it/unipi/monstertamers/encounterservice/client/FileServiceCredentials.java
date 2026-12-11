package it.unipi.monstertamers.encounterservice.client;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import org.springframework.stereotype.Component;

import it.unipi.monstertamers.encounterservice.EncounterProperties;

/**
 * Reads a rotating service token from the configured file for each call. Player-scoped token minting (the token must
 * carry the acting player id) is an identity-provider concern; replace this bean with a token-exchange implementation.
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
		EncounterProperties.Remote remote = COLLECTION.equals(target) ? properties.collection() : properties.player();
		if (remote == null || remote.tokenFile() == null || remote.tokenFile().isBlank()) {
			throw RemoteCallException.unavailable();
		}
		try (var input = Files.newInputStream(Path.of(remote.tokenFile()))) {
			byte[] bytes = input.readNBytes(MAX_TOKEN_BYTES + 1);
			String token = new String(bytes, StandardCharsets.UTF_8).trim();
			if (bytes.length > MAX_TOKEN_BYTES || token.isEmpty() || token.contains("\r") || token.contains("\n")) {
				throw RemoteCallException.unavailable();
			}
			return token;
		}
		catch (IOException | RuntimeException error) {
			throw RemoteCallException.unavailable();
		}
	}

}
