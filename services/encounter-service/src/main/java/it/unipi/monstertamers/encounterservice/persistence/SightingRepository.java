package it.unipi.monstertamers.encounterservice.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import it.unipi.monstertamers.encounterservice.rules.Rarity;
import it.unipi.monstertamers.encounterservice.rules.Stats;

@Repository
public class SightingRepository {

	private static final String COLUMNS = """
			sighting_id, player_id, sighting_version, species_id, rarity, tier, rules_version, content_version,
			jitter_force, jitter_cunning, jitter_empathy, status, created_at""";

	private static final RowMapper<Sighting> MAPPER = SightingRepository::map;

	public record Request(String requestDigest, UUID sightingId) {
	}

	private final JdbcTemplate jdbc;

	public SightingRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	private static Sighting map(ResultSet rs, int row) throws SQLException {
		return new Sighting(rs.getObject("sighting_id", UUID.class), rs.getObject("player_id", UUID.class),
				rs.getInt("sighting_version"), rs.getObject("species_id", UUID.class),
				Rarity.valueOf(rs.getString("rarity")), rs.getInt("tier"), rs.getString("rules_version"),
				rs.getString("content_version"),
				new Stats(rs.getInt("jitter_force"), rs.getInt("jitter_cunning"), rs.getInt("jitter_empathy")),
				rs.getString("status"), rs.getObject("created_at", OffsetDateTime.class).toInstant());
	}

	/** The single OPEN or RESERVED sighting, if any (enforced unique by a partial index). */
	public Optional<Sighting> findLive(UUID playerId) {
		return jdbc.query("SELECT " + COLUMNS + " FROM encounter_service.sightings WHERE player_id = ? "
				+ "AND status IN ('OPEN', 'RESERVED')", MAPPER, playerId).stream().findFirst();
	}

	public Optional<Sighting> find(UUID sightingId, UUID playerId) {
		return jdbc.query("SELECT " + COLUMNS + " FROM encounter_service.sightings WHERE sighting_id = ? "
				+ "AND player_id = ?", MAPPER, sightingId, playerId).stream().findFirst();
	}

	public void insert(Sighting sighting) {
		jdbc.update("""
				INSERT INTO encounter_service.sightings (sighting_id, player_id, sighting_version, species_id, rarity,
				    tier, rules_version, content_version, jitter_force, jitter_cunning, jitter_empathy, status)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'OPEN')""", sighting.sightingId(), sighting.playerId(),
				sighting.sightingVersion(), sighting.speciesId(), sighting.rarity().name(), sighting.tier(),
				sighting.rulesVersion(), sighting.contentVersion(), sighting.jitter().force(),
				sighting.jitter().cunning(), sighting.jitter().empathy());
	}

	/** OPEN -> RESERVED only for the matching player and version; returns false when unavailable. */
	public boolean reserve(UUID sightingId, UUID playerId, int version) {
		return jdbc.update("""
				UPDATE encounter_service.sightings SET status = 'RESERVED', updated_at = clock_timestamp()
				WHERE sighting_id = ? AND player_id = ? AND sighting_version = ? AND status = 'OPEN'""", sightingId,
				playerId, version) == 1;
	}

	/** Rejected admission releases the reservation. */
	public boolean release(UUID sightingId) {
		return jdbc.update("""
				UPDATE encounter_service.sightings SET status = 'OPEN', updated_at = clock_timestamp()
				WHERE sighting_id = ? AND status = 'RESERVED'""", sightingId) == 1;
	}

	public Optional<Request> findRequest(UUID playerId, String key) {
		return jdbc.query("SELECT request_digest, sighting_id FROM encounter_service.sighting_requests "
				+ "WHERE player_id = ? AND idempotency_key = ?",
				(rs, row) -> new Request(rs.getString("request_digest"), rs.getObject("sighting_id", UUID.class)),
				playerId, key).stream().findFirst();
	}

	public void insertRequest(UUID playerId, String key, String digest, UUID sightingId) {
		jdbc.update("INSERT INTO encounter_service.sighting_requests (player_id, idempotency_key, request_digest, "
				+ "sighting_id) VALUES (?, ?, ?, ?)", playerId, key, digest, sightingId);
	}

}
