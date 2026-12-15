package it.unipi.monstertamers.encounterservice.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class EncounterRepository {

	private static final String SELECT = """
			SELECT e.encounter_id, e.player_id, e.result_seq, e.rules_version, e.content_version, e.policy_digest,
			       e.result_digest, e.tier, e.wild_species_id, e.outcome, e.details::text AS details,
			       e.effects_status, e.recorded_at,
			       i.collection_receipt ->> 'receiptId' AS collection_receipt_id,
			       i.standing_receipt ->> 'receiptId' AS standing_receipt_id
			FROM encounter_service.encounters e
			JOIN encounter_service.settlement_intents i ON i.encounter_id = e.encounter_id
			""";
	private static final RowMapper<StoredEncounter> MAPPER = EncounterRepository::map;

	public record Commit(long resultSeq, Instant recordedAt, boolean created) {
	}

	private final JdbcTemplate jdbc;

	public EncounterRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	private static StoredEncounter map(ResultSet rs, int row) throws SQLException {
		return new StoredEncounter(rs.getObject("encounter_id", UUID.class), rs.getObject("player_id", UUID.class),
				rs.getLong("result_seq"), rs.getString("rules_version"), rs.getString("content_version"),
				rs.getString("policy_digest"), rs.getString("result_digest"), rs.getInt("tier"),
				rs.getObject("wild_species_id", UUID.class), rs.getString("outcome"), rs.getString("details"),
				rs.getString("effects_status"), rs.getObject("recorded_at", OffsetDateTime.class).toInstant(),
				rs.getString("collection_receipt_id"), rs.getString("standing_receipt_id"));
	}

	/**
	 * E1: atomically commits the immutable result, the next resultSeq and the Collection delivery intent, consumes the
	 * sighting and releases the gameplay gate. Must run inside the caller's transaction.
	 */
	public Commit commit(UUID operationId, UUID playerId, UUID encounterId, UUID sightingId, String rulesVersion,
			String contentVersion, String policyDigest, String resultDigest, int tier, UUID wildSpecies,
			String outcome, String detailsJson) {
		return jdbc.queryForObject("""
				SELECT out_result_seq, out_recorded_at, out_created FROM encounter_service.commit_encounter_result(
				    ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb)""",
				(rs, row) -> new Commit(rs.getLong("out_result_seq"),
						rs.getObject("out_recorded_at", OffsetDateTime.class).toInstant(), rs.getBoolean("out_created")),
				operationId, playerId, encounterId, sightingId, rulesVersion, contentVersion, policyDigest,
				resultDigest, tier, wildSpecies, outcome, detailsJson);
	}

	public Optional<StoredEncounter> find(UUID encounterId, UUID playerId) {
		return jdbc.query(SELECT + "WHERE e.encounter_id = ? AND e.player_id = ?", MAPPER, encounterId, playerId)
			.stream().findFirst();
	}

	/** History page, newest first by (recordedAt, encounterId); returns up to limit + 1 rows. */
	public List<StoredEncounter> list(UUID playerId, int limit, Instant beforeRecordedAt, UUID beforeEncounterId) {
		if (beforeRecordedAt == null) {
			return jdbc.query(SELECT + "WHERE e.player_id = ? ORDER BY e.recorded_at DESC, e.encounter_id DESC LIMIT ?",
					MAPPER, playerId, limit + 1);
		}
		return jdbc.query(SELECT + "WHERE e.player_id = ? AND (e.recorded_at, e.encounter_id) < (?, ?) "
				+ "ORDER BY e.recorded_at DESC, e.encounter_id DESC LIMIT ?", MAPPER, playerId,
				OffsetDateTime.ofInstant(beforeRecordedAt, ZoneOffset.UTC), beforeEncounterId, limit + 1);
	}

}
