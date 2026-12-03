package it.unipi.monstertamers.playerservice.reward;

import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class StandingReceiptRepository {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final JdbcTemplate jdbc;

    public StandingReceiptRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public Optional<StoredReceipt> find(UUID encounterId) {
        return jdbc.query("SELECT command::text, request_digest, receipt::text FROM player_service.standing_receipts WHERE encounter_id = ?",
                (rs, row) -> new StoredReceipt(JSON.readValue(rs.getString(1), StandingCommand.class),
                        rs.getString(2), JSON.readValue(rs.getString(3), StandingReceipt.class)), encounterId)
                .stream().findFirst();
    }

    public SettlementResult settle(StandingCommand command, int bonus, UUID entitlementId) {
        try {
            String value = jdbc.queryForObject("SELECT player_service.settle_standing(?::jsonb, ?, ?, ?)::text", String.class,
                    JSON.writeValueAsString(command), RewardDigests.command(command), bonus, entitlementId);
            var result = JSON.readTree(value);
            return new SettlementResult(result.path("created").asBoolean(),
                    JSON.treeToValue(result.path("receipt"), StandingReceipt.class));
        } catch (DataAccessException error) {
            Throwable cause = error;
            while (cause != null) {
                if (cause instanceof SQLException sql) {
                    String state = sql.getSQLState();
                    if ("P1001".equals(state)) throw new RewardException(409, "KEY_CONFLICT", false);
                    if ("P1002".equals(state)) throw new RewardException(409, "SEQUENCE_GAP", true);
                    if ("P1003".equals(state)) throw new RewardException(422, "NOT_READY", false);
                    if ("P1004".equals(state)) throw new RewardException(400, "INVALID_REQUEST", false);
                }
                cause = cause.getCause();
            }
            throw new RewardException(503, "DEPENDENCY_UNAVAILABLE", true);
        }
    }

    public record StoredReceipt(StandingCommand command, String requestDigest, StandingReceipt receipt) { }
    public record SettlementResult(boolean created, StandingReceipt receipt) { }
}
