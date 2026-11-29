package it.unipi.monstertamers.playerservice.onboarding;

import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import static it.unipi.monstertamers.playerservice.onboarding.Onboarding.*;

@Repository
public class OnboardingRepository {
    private final JdbcTemplate jdbc;
    public OnboardingRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    public Ack start(UUID player, String key, String rules) {
        return database(() -> new Ack(jdbc.queryForObject("SELECT player_service.start_onboarding(?,?,?)", UUID.class,
                player,key,rules),"PENDING"));
    }
    public Source source(UUID player) {
        return database(() -> jdbc.query("""
                SELECT o.player_id,o.grant_id,o.rules_version,o.policy_digest FROM player_service.starter_onboarding o
                JOIN player_service.player_state s USING(player_id) WHERE o.player_id=? AND s.charter IS NOT NULL
                """, (rs,row) -> new Source(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getString(3),rs.getString(4),true,true),player)
                .stream().findFirst().orElseThrow(() -> new OnboardingException(404,"RESOURCE_NOT_FOUND",false)));
    }
    public List<Intent> claim() {
        return database(() -> jdbc.query("SELECT player_id,grant_id,rules_version,policy_digest FROM player_service.claim_onboarding(1)",
                (rs,row) -> new Intent(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getString(3),rs.getString(4))));
    }
    public void complete(Intent expected, Receipt receipt) {
        Onboarding.verify(expected,receipt);
        database(() -> jdbc.queryForObject("SELECT player_service.complete_onboarding(?,?,?::jsonb)",Object.class,
                expected.playerId(),expected.grantId(),OnboardingJson.mapper().writeValueAsString(receipt)));
    }
    public void defer(Intent intent) {
        database(() -> jdbc.queryForObject("SELECT player_service.defer_onboarding(?,?)",Object.class,intent.playerId(),intent.grantId()));
    }
    private static <T> T database(Supplier<T> work) {
        try { return work.get(); }
        catch (DataAccessException error) {
            for (Throwable cause=error;cause!=null;cause=cause.getCause()) {
                if(cause instanceof SQLException sql) {
                    switch(sql.getSQLState() == null ? "" : sql.getSQLState()) {
                        case "P1100": throw new OnboardingException(400,"INVALID_REQUEST",false);
                        case "P1104": throw new OnboardingException(404,"RESOURCE_NOT_FOUND",false);
                        case "P1109": throw new OnboardingException(409,"KEY_CONFLICT",false);
                        case "P1110": throw new OnboardingException(409,"RULESET_MISMATCH",false);
                        case "P1122": throw new OnboardingException(422,"NOT_READY",false);
                        default: break;
                    }
                }
            }
            throw OnboardingException.unavailable();
        }
    }
}
