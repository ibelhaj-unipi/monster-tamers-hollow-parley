package it.unipi.monstertamers.encounterservice.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class OperationRepository {

	private static final String COLUMNS = "operation_id, player_id, idempotency_key, request_digest, sighting_id, "
			+ "encounter_id, status, rejection_code, created_at";
	private static final RowMapper<Operation> MAPPER = OperationRepository::map;

	private final JdbcTemplate jdbc;

	public OperationRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	private static Operation map(ResultSet rs, int row) throws SQLException {
		return new Operation(rs.getObject("operation_id", UUID.class), rs.getObject("player_id", UUID.class),
				rs.getString("idempotency_key"), rs.getString("request_digest"), rs.getObject("sighting_id", UUID.class),
				rs.getObject("encounter_id", UUID.class), rs.getString("status"), rs.getString("rejection_code"),
				rs.getObject("created_at", OffsetDateTime.class).toInstant());
	}

	/** Inserts an ADMISSION_PENDING operation; the unique gate index rejects a second in-flight admission. */
	public void insert(UUID operationId, UUID playerId, String key, String digest, UUID sightingId, UUID encounterId) {
		jdbc.update("""
				INSERT INTO encounter_service.encounter_operations (operation_id, player_id, idempotency_key,
				    request_digest, sighting_id, encounter_id) VALUES (?, ?, ?, ?, ?, ?)""", operationId, playerId, key,
				digest, sightingId, encounterId);
	}

	public Optional<Operation> findByKey(UUID playerId, String key) {
		return jdbc.query("SELECT " + COLUMNS + " FROM encounter_service.encounter_operations "
				+ "WHERE player_id = ? AND idempotency_key = ?", MAPPER, playerId, key).stream().findFirst();
	}

	public Optional<Operation> find(UUID operationId, UUID playerId) {
		return jdbc.query("SELECT " + COLUMNS + " FROM encounter_service.encounter_operations "
				+ "WHERE operation_id = ? AND player_id = ?", MAPPER, operationId, playerId).stream().findFirst();
	}

	public Optional<Operation> findById(UUID operationId) {
		return jdbc.query("SELECT " + COLUMNS + " FROM encounter_service.encounter_operations "
				+ "WHERE operation_id = ?", MAPPER, operationId).stream().findFirst();
	}

	public boolean markResolving(UUID operationId) {
		return jdbc.update("UPDATE encounter_service.encounter_operations SET status = 'RESOLVING', "
				+ "updated_at = clock_timestamp() WHERE operation_id = ? AND status = 'ADMISSION_PENDING'",
				operationId) == 1;
	}

	public boolean reject(UUID operationId, String code) {
		return jdbc.update("UPDATE encounter_service.encounter_operations SET status = 'ADMISSION_REJECTED', "
				+ "rejection_code = ?, updated_at = clock_timestamp() WHERE operation_id = ? "
				+ "AND status IN ('ADMISSION_PENDING', 'RESOLVING')", code, operationId) == 1;
	}

	/** Operations that have been in flight longer than the timeout, judged by the database clock. */
	public List<Operation> findStale(int timeoutSeconds) {
		return jdbc.query("SELECT " + COLUMNS + " FROM encounter_service.encounter_operations "
				+ "WHERE status IN ('ADMISSION_PENDING', 'RESOLVING') "
				+ "AND created_at < clock_timestamp() - make_interval(secs => ?)", MAPPER, timeoutSeconds);
	}

}
