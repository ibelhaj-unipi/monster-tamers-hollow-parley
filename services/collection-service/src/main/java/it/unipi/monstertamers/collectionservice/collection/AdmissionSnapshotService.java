package it.unipi.monstertamers.collectionservice.collection;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.json.JsonMapper;

@Service
public class AdmissionSnapshotService {
	private static final JsonMapper JSON = JsonMapper.builder().build();
	private final TeamService teams;
	private final JdbcTemplate jdbc;
	private final TransactionTemplate transaction;
	private final String contentVersion;

	public AdmissionSnapshotService(TeamService teams, JdbcTemplate jdbc, PlatformTransactionManager manager,
			@Value("${collection.encounter.content-version}") String contentVersion) {
		this.teams = teams;
		this.jdbc = jdbc;
		this.transaction = new TransactionTemplate(manager);
		this.transaction.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
		this.contentVersion = contentVersion;
	}

	public record Snapshot(UUID snapshotId, UUID encounterId, UUID teamId, UUID playerId,
			String teamVersion, String rulesVersion, String contentVersion,
			String collectionAppliedResultSeq, List<Member> members) { }

	public record Member(int position, UUID monsterId, UUID speciesId, String speciesVersion,
			SpeciesDtos.BaseAttributes baseAttributes, int bond, String habitat, String trait,
			String rarity, String entryVersion) {
		static Member from(TeamSnapshotDtos.MemberSnapshot m) {
			String trait = m.trait().axis() == null ? m.trait().kind() : m.trait().kind() + "_" + m.trait().axis();
			return new Member(m.position(), m.monsterId(), m.speciesId(), m.speciesVersion(), m.baseAttributes(),
					m.bond(), m.habitat(), trait, m.rarity(), Long.toString(m.entryVersion()));
		}
	}

	public record Result(boolean created, Snapshot snapshot) { }

	public Result admit(UUID player, UUID team, UUID encounter, long version, String rules) {
		try {
			return transaction.execute(status -> {
				var existing = find(encounter);
				if (existing.isPresent()) return replay(existing.get(), player, team, version, rules);

				var current = teams.snapshot(player, team, encounter, version, rules);
				String applied = jdbc.queryForObject("""
						SELECT coalesce(max(result_seq), 0)::text
						FROM collection_service.capture_receipt WHERE player_id = ?
						""", String.class, player);
				var snapshot = new Snapshot(UUID.randomUUID(), encounter, team, player, Long.toString(version),
						rules, contentVersion, applied, current.members().stream().map(Member::from).toList());
				jdbc.update("""
						INSERT INTO collection_service.team_snapshot (encounter_id, snapshot_id, snapshot)
						VALUES (?, ?, CAST(? AS jsonb))
						""", encounter, snapshot.snapshotId(), JSON.writeValueAsString(snapshot));
				return new Result(true, snapshot);
			});
		}
		catch (DuplicateKeyException race) {
			// A competing admission committed after this transaction's repeatable-read snapshot.
			return replay(find(encounter).orElseThrow(() -> race), player, team, version, rules);
		}
	}

	private Optional<Snapshot> find(UUID encounter) {
		return jdbc.query("SELECT snapshot FROM collection_service.team_snapshot WHERE encounter_id = ?",
				(rs, row) -> JSON.readValue(rs.getString(1), Snapshot.class), encounter).stream().findFirst();
	}

	private Result replay(Snapshot snapshot, UUID player, UUID team, long version, String rules) {
		if (!snapshot.playerId().equals(player) || !snapshot.teamId().equals(team)
				|| !snapshot.teamVersion().equals(Long.toString(version)) || !snapshot.rulesVersion().equals(rules)) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "Encounter already has a different snapshot");
		}
		return new Result(false, snapshot);
	}
}
