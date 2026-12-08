package it.unipi.monstertamers.encounterservice.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class SettlementRepository {

	private static final String COLUMNS = """
			encounter_id, player_id, result_seq, capture_command::text AS capture_command,
			collection_receipt::text AS collection_receipt, collection_receipt_digest,
			standing_command::text AS standing_command, standing_receipt::text AS standing_receipt, status, attempts""";
	private static final RowMapper<SettlementIntent> MAPPER = SettlementRepository::map;

	private final JdbcTemplate jdbc;

	public SettlementRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	private static SettlementIntent map(ResultSet rs, int row) throws SQLException {
		return new SettlementIntent(rs.getObject("encounter_id", UUID.class), rs.getObject("player_id", UUID.class),
				rs.getLong("result_seq"), rs.getString("capture_command"), rs.getString("collection_receipt"),
				rs.getString("collection_receipt_digest"), rs.getString("standing_command"),
				rs.getString("standing_receipt"), rs.getString("status"), rs.getInt("attempts"));
	}

	public Optional<SettlementIntent> find(UUID encounterId) {
		return jdbc.query("SELECT " + COLUMNS + " FROM encounter_service.settlement_intents WHERE encounter_id = ?",
				MAPPER, encounterId).stream().findFirst();
	}

	/**
	 * Leases due PENDING intents. Within one player only the lowest unreconciled resultSeq is eligible so Collection
	 * and Player see contiguous sequences.
	 */
	public List<SettlementIntent> claimDue(int limit, int leaseSeconds) {
		return jdbc.query("""
				UPDATE encounter_service.settlement_intents i
				SET lease_until = clock_timestamp() + make_interval(secs => ?),
				    attempts = LEAST(i.attempts + 1, 1000000)
				FROM (SELECT s.encounter_id FROM encounter_service.settlement_intents s
				      WHERE s.status = 'PENDING' AND s.next_attempt_at <= clock_timestamp()
				        AND (s.lease_until IS NULL OR s.lease_until <= clock_timestamp())
				        AND NOT EXISTS (SELECT 1 FROM encounter_service.settlement_intents p
				                        WHERE p.player_id = s.player_id AND p.result_seq < s.result_seq
				                          AND p.status <> 'RECONCILED')
				      ORDER BY s.next_attempt_at, s.player_id, s.result_seq
				      FOR UPDATE OF s SKIP LOCKED LIMIT ?) due
				WHERE i.encounter_id = due.encounter_id
				RETURNING i.encounter_id, i.player_id, i.result_seq, i.capture_command::text AS capture_command,
				    i.collection_receipt::text AS collection_receipt, i.collection_receipt_digest,
				    i.standing_command::text AS standing_command, i.standing_receipt::text AS standing_receipt,
				    i.status, i.attempts""", MAPPER, leaseSeconds, limit);
	}

	public void saveCollectionReceipt(UUID encounterId, String receiptJson, String digest, String standingCommandJson) {
		jdbc.update("""
				UPDATE encounter_service.settlement_intents SET collection_receipt = ?::jsonb,
				    collection_receipt_digest = ?, standing_command = ?::jsonb, last_error_code = NULL
				WHERE encounter_id = ? AND status = 'PENDING' AND collection_receipt IS NULL""", receiptJson, digest,
				standingCommandJson, encounterId);
	}

	/** Stores the Player receipt and marks the intent RECONCILED; a trigger projects it to result and operation. */
	public void saveStandingReceiptAndReconcile(UUID encounterId, String receiptJson) {
		jdbc.update("""
				UPDATE encounter_service.settlement_intents SET standing_receipt = ?::jsonb, status = 'RECONCILED',
				    lease_until = NULL, last_error_code = NULL
				WHERE encounter_id = ? AND status = 'PENDING' AND collection_receipt IS NOT NULL
				  AND standing_receipt IS NULL""", receiptJson, encounterId);
	}

	/** Leaves the intent PENDING and schedules a bounded exponential retry. */
	public void defer(UUID encounterId, String errorCode) {
		jdbc.update("""
				UPDATE encounter_service.settlement_intents SET lease_until = NULL, last_error_code = ?,
				    next_attempt_at = clock_timestamp()
				        + make_interval(secs => LEAST(300, 5 * power(2, LEAST(GREATEST(attempts - 1, 0), 6))))
				WHERE encounter_id = ? AND status = 'PENDING'""", errorCode, encounterId);
	}

	public void requireReview(UUID encounterId, String errorCode) {
		jdbc.update("""
				UPDATE encounter_service.settlement_intents SET status = 'REQUIRES_REVIEW', lease_until = NULL,
				    last_error_code = ? WHERE encounter_id = ? AND status = 'PENDING'""", errorCode, encounterId);
	}

}
