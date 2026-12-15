package it.unipi.monstertamers.encounterservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import it.unipi.monstertamers.encounterservice.client.FileServiceCredentials;
import it.unipi.monstertamers.encounterservice.client.RemoteCallException;
import it.unipi.monstertamers.encounterservice.client.ServiceCredentials;

class FileServiceCredentialsTests {

	private static final String DIGEST = "a".repeat(64);
	private static final UUID ALICE = UUID.fromString("00000000-0000-4000-8000-0000000000aa");
	private static final UUID BOB = UUID.fromString("00000000-0000-4000-8000-0000000000bb");

	@TempDir
	Path temp;

	@Test
	void directorySelectsPerPlayerTokenWithoutSharingAFile() throws Exception {
		Path collection = Files.createDirectories(temp.resolve("collection"));
		Path player = Files.createDirectories(temp.resolve("player"));
		Files.writeString(collection.resolve(ALICE + ".jwt"), "collection-alice");
		Files.writeString(collection.resolve(BOB + ".jwt"), "collection-bob");
		Files.writeString(player.resolve(ALICE + ".jwt"), "player-alice");
		var properties = new EncounterProperties("v1.0", "v1.0", DIGEST,
				new EncounterProperties.Remote("https://collection.test", "", "", collection.toString()),
				new EncounterProperties.Remote("https://player.test", "", "", player.toString()),
				new EncounterProperties.Settlement(false, 5000, 10), 120);
		var credentials = new FileServiceCredentials(properties);

		assertThat(credentials.bearer(ServiceCredentials.COLLECTION, ALICE)).isEqualTo("collection-alice");
		assertThat(credentials.bearer(ServiceCredentials.COLLECTION, BOB)).isEqualTo("collection-bob");
		assertThat(credentials.bearer(ServiceCredentials.PLAYER, ALICE)).isEqualTo("player-alice");
		assertThatThrownBy(() -> credentials.bearer(ServiceCredentials.PLAYER, BOB))
			.isInstanceOf(RemoteCallException.class);
	}

	@Test
	void singleTokenFileRemainsAsFixtureFallback() throws Exception {
		Path file = temp.resolve("shared.jwt");
		Files.writeString(file, "shared-token");
		var properties = new EncounterProperties("v1.0", "v1.0", DIGEST,
				new EncounterProperties.Remote("https://collection.test", "", file.toString(), ""),
				new EncounterProperties.Remote("https://player.test", "", file.toString(), ""),
				new EncounterProperties.Settlement(false, 5000, 10), 120);
		var credentials = new FileServiceCredentials(properties);

		assertThat(credentials.bearer(ServiceCredentials.COLLECTION, ALICE)).isEqualTo("shared-token");
		assertThat(credentials.bearer(ServiceCredentials.PLAYER, BOB)).isEqualTo("shared-token");
	}

	@Test
	void directoryTakesPrecedenceAndRejectsTraversal() throws Exception {
		Path directory = Files.createDirectories(temp.resolve("tokens"));
		Files.writeString(directory.resolve(ALICE + ".jwt"), "bound");
		Path shared = temp.resolve("ignored.jwt");
		Files.writeString(shared, "should-not-load");
		var properties = new EncounterProperties("v1.0", "v1.0", DIGEST,
				new EncounterProperties.Remote("https://collection.test", "", shared.toString(), directory.toString()),
				null, new EncounterProperties.Settlement(false, 5000, 10), 120);
		var credentials = new FileServiceCredentials(properties);

		assertThat(credentials.bearer(ServiceCredentials.COLLECTION, ALICE)).isEqualTo("bound");
		assertThatThrownBy(() -> credentials.bearer(ServiceCredentials.COLLECTION, null))
			.isInstanceOf(RemoteCallException.class);
	}

}
