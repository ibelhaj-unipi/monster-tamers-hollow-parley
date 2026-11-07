package it.unipi.monstertamers.playerservice.player.persistence;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import it.unipi.monstertamers.playerservice.player.domain.Player;

@Repository
public class PlayerRepository {

	private static final String FIND_BY_IDENTITY = """
			SELECT player_id, oidc_issuer, oidc_subject, display_name, created_at, updated_at
			FROM player_service.players
			WHERE oidc_issuer = ? AND oidc_subject = ?
			""";

	private final JdbcTemplate jdbcTemplate;

	public PlayerRepository(JdbcTemplate jdbcTemplate) {
		this.jdbcTemplate = jdbcTemplate;
	}

	public Player createOrGet(String oidcIssuer, String oidcSubject, String displayName) {
		if (oidcIssuer == null || oidcIssuer.isBlank()) {
			throw new IllegalArgumentException("OIDC issuer must be nonempty");
		}
		if (oidcSubject == null || oidcSubject.isBlank()) {
			throw new IllegalArgumentException("OIDC subject must be nonempty");
		}

		jdbcTemplate.update("""
				INSERT INTO player_service.players (player_id, oidc_issuer, oidc_subject, display_name)
				VALUES (?, ?, ?, ?)
				ON CONFLICT (oidc_issuer, oidc_subject) DO NOTHING
				""", UUID.randomUUID(), oidcIssuer, oidcSubject, displayName);

		return findByOidcIdentity(oidcIssuer, oidcSubject)
				.orElseThrow(() -> new IllegalStateException("Player was not available after provisioning"));
	}

	public Optional<Player> findByOidcIdentity(String oidcIssuer, String oidcSubject) {
		return jdbcTemplate.query(FIND_BY_IDENTITY, (resultSet, rowNumber) -> new Player(
				resultSet.getObject("player_id", UUID.class),
				resultSet.getString("oidc_issuer"),
				resultSet.getString("oidc_subject"),
				resultSet.getString("display_name"),
				resultSet.getObject("created_at", OffsetDateTime.class),
				resultSet.getObject("updated_at", OffsetDateTime.class)),
				oidcIssuer, oidcSubject).stream().findFirst();
	}
}