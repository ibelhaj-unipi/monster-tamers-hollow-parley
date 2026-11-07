package it.unipi.monstertamers.playerservice;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import it.unipi.monstertamers.playerservice.player.domain.Player;

class PlayerServiceApplicationTests {

	@Test
	void playerAllowsANullDisplayName() {
		Player player = new Player(UUID.randomUUID(), "https://identity.example.test", "subject",
				null, OffsetDateTime.now(), OffsetDateTime.now());

		assertThat(player.displayName()).isNull();
	}

}
