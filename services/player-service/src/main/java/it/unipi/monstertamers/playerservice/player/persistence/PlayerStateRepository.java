package it.unipi.monstertamers.playerservice.player.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import it.unipi.monstertamers.playerservice.player.api.PlayerStateResponse;
import it.unipi.monstertamers.playerservice.player.domain.Charter;

@Repository
public class PlayerStateRepository {
    private final JdbcTemplate jdbc;
    public PlayerStateRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    public void initialize(UUID playerId) {
        jdbc.update("INSERT INTO player_service.player_state (player_id) VALUES (?) ON CONFLICT DO NOTHING", playerId);
    }
    public Optional<PlayerStateResponse> find(UUID playerId) {
        return jdbc.query("""
                SELECT s.charter,s.standing,
                    CASE WHEN o.player_id IS NULL THEN 'NOT_STARTED' WHEN o.receipt IS NULL THEN 'PENDING' ELSE 'READY' END AS onboarding_status,
                    coalesce(o.rules_version,'v1.0') AS rules_version
                FROM player_service.player_state s LEFT JOIN player_service.starter_onboarding o USING(player_id) WHERE s.player_id = ?
                """, (rs, row) -> {
            var standing = rs.getBigDecimal("standing").toBigIntegerExact();
            var charter = rs.getString("charter");
            return new PlayerStateResponse(playerId, charter == null ? null : Charter.valueOf(charter),
                standing.toString(), PlayerStateResponse.rankFor(standing),rs.getString("onboarding_status"),rs.getString("rules_version"));
        }, playerId).stream().findFirst();
    }
    public boolean selectCharter(UUID playerId, Charter charter) {
        return jdbc.update("UPDATE player_service.player_state SET charter = ?, updated_at = CURRENT_TIMESTAMP WHERE player_id = ? AND charter IS NULL", charter.name(), playerId) == 1;
    }
}
