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
			standing_command::text AS standing_command, standing_receipt::text AS standing_receipt, status, attempts,
			lease_id""";
	private static final RowMapper<SettlementIntent> MAPPER = SettlementRepository::map;

	private final JdbcTemplate jdbc;

	public SettlementRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	private static SettlementIntent map(ResultSet rs, int row) throws SQLException {
		return new SettlementIntent(rs.getObject("encounter_id", UUID.class), rs.getObject("player_id", UUID.class),
				rs.getLong("result_seq"), rs.getString("capture_command"), rs.getString("collection_receipt"),
				rs.getString("collection_receipt_digest"), rs.getString("standing_command"),
				rs.getString("standing_receipt"), rs.getString("status"), rs.getInt("attempts"),
				rs.getObject("lease_id", UUID.class));
	}

	public Optional<SettlementIntent> find(UUID encounterId) {
		return jdbc.query("SELECT " + COLUMNS + " FROM encounter_service.settlement_intents WHERE encounter_id = ?",
				MAPPER, encounterId).stream().findFirst();
	}

	/**
	 * Leases due PENDING intents. Within one player only the lowest unreconciled resultSeq is eligible so Collection
	 * and Player see contiguous sequences. Each claimed row receives a fresh lease_id that must fence later updates.
	 */
	public List<SettlementIntent> claimDue(int limit, int leaseSeconds) {
		return jdbc.query("""
				UPDATE encounter_service.settlement_intents i
				SET lease_until = clock_timestamp() + make_interval(secs => ?),
				    lease_id = gen_random_uuid(),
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
				    i.status, i.attempts, i.lease_id""", MAPPER, leaseSeconds, limit);
	}

	/**
	 * Claims one PENDING intent immediately for an explicit process attempt, ignoring next_attempt_at backoff but still
	 * refusing an unexpired foreign lease.
	 */
	public Optional<SettlementIntent> claim(UUID encounterId, int leaseSeconds) {
		return jdbc.query("""
				UPDATE encounter_service.settlement_intents
				SET lease_until = clock_timestamp() + make_interval(secs => ?),
				    lease_id = gen_random_uuid(),
				    attempts = LEAST(attempts + 1, 1000000)
				WHERE encounter_id = ? AND status = 'PENDING'
				  AND (lease_until IS NULL OR lease_until <= clock_timestamp())
				RETURNING encounter_id, player_id, result_seq, capture_command::text AS capture_command,
				    collection_receipt::text AS collection_receipt, collection_receipt_digest,
				    standing_command::text AS standing_command, standing_receipt::text AS standing_receipt,
				    status, attempts, lease_id""", MAPPER, leaseSeconds, encounterId).stream().findFirst();
	}

	public boolean saveCollectionReceipt(UUID encounterId, UUID leaseId, String receiptJson, String digest,
			String standingCommandJson) {
		return jdbc.update("""
				UPDATE encounter_service.settlement_intents SET collection_receipt = ?::jsonb,
				    collection_receipt_digest = ?, standing_command = ?::jsonb, last_error_code = NULL,
				    updated_at = clock_timestamp()
				WHERE encounter_id = ? AND status = 'PENDING' AND lease_id = ? AND collection_receipt IS NULL""",
				receiptJson, digest, standingCommandJson, encounterId, leaseId) == 1;
	}

	/** Stores the Player receipt and marks the intent RECONCILED; a trigger projects it to result and operation. */
	public boolean saveStandingReceiptAndReconcile(UUID encounterId, UUID leaseId, String receiptJson) {
		return jdbc.update("""
				UPDATE encounter_service.settlement_intents SET standing_receipt = ?::jsonb, status = 'RECONCILED',
				    lease_until = NULL, lease_id = NULL, last_error_code = NULL, updated_at = clock_timestamp()
				WHERE encounter_id = ? AND status = 'PENDING' AND lease_id = ? AND collection_receipt IS NOT NULL
				  AND standing_receipt IS NULL""", receiptJson, encounterId, leaseId) == 1;
	}

	/** Leaves the intent PENDING and schedules a bounded exponential retry. */
	public boolean defer(UUID encounterId, UUID leaseId, String errorCode) {
		return jdbc.update("""
				UPDATE encounter_service.settlement_intents SET lease_until = NULL, lease_id = NULL, last_error_code = ?,
				    next_attempt_at = clock_timestamp()
				        + make_interval(secs => LEAST(300, 5 * power(2, LEAST(GREATEST(attempts - 1, 0), 6)))),
				    updated_at = clock_timestamp()
				WHERE encounter_id = ? AND status = 'PENDING' AND lease_id = ?""", errorCode, encounterId, leaseId) == 1;
	}

	public boolean requireReview(UUID encounterId, UUID leaseId, String errorCode) {
		return jdbc.update("""
				UPDATE encounter_service.settlement_intents SET status = 'REQUIRES_REVIEW', lease_until = NULL,
				    lease_id = NULL, last_error_code = ?, updated_at = clock_timestamp()
				WHERE encounter_id = ? AND status = 'PENDING' AND lease_id = ?""", errorCode, encounterId, leaseId) == 1;
	}

}
