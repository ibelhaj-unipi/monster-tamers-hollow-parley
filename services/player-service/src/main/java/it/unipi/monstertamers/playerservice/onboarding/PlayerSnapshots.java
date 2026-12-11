package it.unipi.monstertamers.playerservice.onboarding;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import it.unipi.monstertamers.playerservice.player.api.PlayerStateResponse;
import it.unipi.monstertamers.playerservice.player.domain.Charter;

@Service
public class PlayerSnapshots {
    private static final String FIELDS = """
            snapshot_id, encounter_id, player_id, tier, charter, standing, progression_version,
            applied_result_seq, rules_version, request_key
            """;

    public record Request(UUID encounterId, UUID playerId, int tier, String rulesVersion) { }
    public record Snapshot(UUID snapshotId, UUID encounterId, UUID playerId, int tier, Charter charter,
            String charterVersion, String standing, int rank, String progressionVersion,
            String playerAppliedResultSeq, String rulesVersion) { }
    public record Result(Snapshot snapshot, boolean created) { }

    private final JdbcTemplate jdbc;

    public PlayerSnapshots(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public Result freeze(Request request, String key) {
        if (request.encounterId() == null || request.tier() < 1 || request.tier() > 3
                || request.rulesVersion() == null || key == null || !key.matches("[A-Za-z0-9._:-]{1,128}")) {
            throw new OnboardingException(400, "INVALID_REQUEST", false);
        }
        var replay = replay(request, key);
        if (replay != null) return replay;
        if (!Onboarding.RULES.equals(request.rulesVersion())) {
            throw new OnboardingException(409, "RULESET_MISMATCH", false);
        }
        var inserted = jdbc.query("""
                INSERT INTO player_service.encounter_snapshots
                    (encounter_id, player_id, tier, charter, standing, progression_version,
                     applied_result_seq, rules_version, request_key)
                SELECT ?, s.player_id, ?, s.charter, s.standing, s.progression_version,
                       s.applied_result_seq, o.rules_version, ?
                FROM player_service.player_state s
                JOIN player_service.starter_onboarding o USING (player_id)
                WHERE s.player_id = ? AND s.charter IS NOT NULL AND o.receipt_id IS NOT NULL
                  AND o.rules_version = ?
                  AND CASE WHEN s.standing >= 120 THEN 3 WHEN s.standing >= 30 THEN 2 ELSE 1 END >= ?
                ON CONFLICT DO NOTHING
                RETURNING
                """ + FIELDS, (rs, row) -> snapshot(rs),
                request.encounterId(), request.tier(), key, request.playerId(), request.rulesVersion(), request.tier());
        if (!inserted.isEmpty()) return new Result(inserted.getFirst(), true);
        replay = replay(request, key);
        if (replay != null) return replay;
        throw new OnboardingException(422, "NOT_READY", false);
    }

    private Result replay(Request request, String key) {
        var existing = jdbc.query("SELECT " + FIELDS + """
                FROM player_service.encounter_snapshots
                WHERE encounter_id = ? OR (player_id = ? AND request_key = ?)
                """, (rs, row) -> {
            var snapshot = snapshot(rs);
            if (!snapshot.encounterId().equals(request.encounterId()) || !snapshot.playerId().equals(request.playerId())
                    || snapshot.tier() != request.tier() || !snapshot.rulesVersion().equals(request.rulesVersion())
                    || !key.equals(rs.getString("request_key"))) {
                throw new OnboardingException(409, "KEY_CONFLICT", false);
            }
            return snapshot;
        }, request.encounterId(), request.playerId(), key);
        return existing.isEmpty() ? null : new Result(existing.getFirst(), false);
    }

    private static Snapshot snapshot(ResultSet rs) throws SQLException {
        var standing = rs.getBigDecimal("standing").toBigIntegerExact();
        return new Snapshot(rs.getObject("snapshot_id", UUID.class), rs.getObject("encounter_id", UUID.class),
                rs.getObject("player_id", UUID.class), rs.getInt("tier"), Charter.valueOf(rs.getString("charter")),
                "1", standing.toString(), PlayerStateResponse.rankFor(standing), rs.getString("progression_version"),
                rs.getBigDecimal("applied_result_seq").toBigIntegerExact().toString(), rs.getString("rules_version"));
    }
}
