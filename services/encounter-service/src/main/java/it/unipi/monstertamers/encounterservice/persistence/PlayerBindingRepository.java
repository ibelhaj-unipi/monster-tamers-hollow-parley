package it.unipi.monstertamers.encounterservice.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Optional local cache of Player's issuer/subject mapping; Player remains authoritative. */
@Repository
public class PlayerBindingRepository {

	private final JdbcTemplate jdbc;

	public PlayerBindingRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	public Optional<UUID> find(String issuer, String subject) {
		return jdbc.query("SELECT player_id FROM encounter_service.player_bindings WHERE oidc_issuer = ? "
				+ "AND oidc_subject = ?", (rs, row) -> rs.getObject("player_id", UUID.class), issuer, subject)
			.stream().findFirst();
	}

	public void record(String issuer, String subject, UUID playerId) {
		jdbc.update("INSERT INTO encounter_service.player_bindings (oidc_issuer, oidc_subject, player_id) "
				+ "VALUES (?, ?, ?) ON CONFLICT DO NOTHING", issuer, subject, playerId);
	}

}
