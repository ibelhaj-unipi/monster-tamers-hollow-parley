package it.unipi.monstertamers.collectionservice.collection;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import it.unipi.monstertamers.collectionservice.persistence.OwnedMonster;
import it.unipi.monstertamers.collectionservice.persistence.OwnedMonsterRepository;
import it.unipi.monstertamers.collectionservice.persistence.Team;
import it.unipi.monstertamers.collectionservice.persistence.TeamMember;
import it.unipi.monstertamers.collectionservice.persistence.TeamMemberRepository;
import it.unipi.monstertamers.collectionservice.persistence.TeamRepository;
import it.unipi.monstertamers.collectionservice.config.TeamLimits;

@Service
@Transactional(readOnly = true)
public class TeamService {
	private final TeamRepository teams;
	private final TeamMemberRepository members;
	private final OwnedMonsterRepository monsters;
	private final TeamValidator validator;
	private final TeamLimits limits;
	private final TeamPlayerWriteLock playerWriteLock;
	private final Clock clock;

	public TeamService(TeamRepository teams, TeamMemberRepository members, OwnedMonsterRepository monsters,
			TeamValidator validator, TeamLimits limits, TeamPlayerWriteLock playerWriteLock, Clock clock) {
		this.teams = teams;
		this.members = members;
		this.monsters = monsters;
		this.validator = validator;
		this.limits = limits;
		this.playerWriteLock = playerWriteLock;
		this.clock = clock;
	}

	@Transactional
	public TeamDtos.TeamView create(UUID playerId, String name, List<UUID> monsterIds) {
		String validName = validator.validateName(name);
		List<OwnedMonster> ownedMonsters = resolveMembers(playerId, monsterIds);
		playerWriteLock.lock(playerId);
		if (teams.countByPlayerId(playerId) >= limits.maxTeams()) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "The player has reached the team limit");
		}
		if (teams.existsByPlayerIdAndNameIgnoreCase(playerId, validName)) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "A team with this name already exists");
		}
		OffsetDateTime now = now();
		Team team = new Team(UUID.randomUUID(), playerId, validName, now, now);
		team.markValid();
		team = teams.saveAndFlush(team);
		members.saveAll(toMembers(team, ownedMonsters));
		members.flush();
		return view(team);
	}

	public TeamDtos.TeamList list(UUID playerId) {
		return new TeamDtos.TeamList(teams.findAllByPlayerIdOrderByCreatedAtAscIdAsc(playerId).stream()
				.map(this::view).toList());
	}

	public TeamDtos.TeamView get(UUID playerId, UUID teamId) {
		return view(team(playerId, teamId));
	}

	@Transactional
	public TeamDtos.TeamView update(UUID playerId, UUID teamId, String name, boolean updateName,
			List<UUID> monsterIds, boolean updateMembers) {
		if (updateName) {
			playerWriteLock.lock(playerId);
		}
		Team team = team(playerId, teamId);
		List<UUID> requestedIds = updateMembers
				? monsterIds
				: members.findAllByTeam_IdOrderByPositionAsc(teamId).stream()
						.map(member -> member.getOwnedMonster().getId()).toList();
		String validName = validator.validateName(updateName ? name : team.getName());
		List<OwnedMonster> resolvedMembers = resolveMembers(playerId, requestedIds);
		if (updateName && teams.existsByPlayerIdAndNameIgnoreCaseAndIdNot(playerId, validName, teamId)) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "A team with this name already exists");
		}

		OffsetDateTime now = now();
		if (!now.isAfter(team.getUpdatedAt())) {
			now = team.getUpdatedAt().plusNanos(1_000);
		}
		if (updateName) team.rename(validName, now);
		else team.touch(now);
		team.markValid();
		teams.flush();

		if (updateMembers) {
			members.deleteAllByTeam_Id(teamId);
			members.flush();
			members.saveAll(toMembers(team, resolvedMembers));
			members.flush();
		}
		return view(team);
	}

	@Transactional
	public void delete(UUID playerId, UUID teamId) {
		Team team = team(playerId, teamId);
		members.deleteAllByTeam_Id(teamId);
		members.flush();
		teams.delete(team);
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public TeamSnapshotDtos.CurrentSnapshot currentSnapshot(UUID playerId, UUID teamId) {
		Team team = team(playerId, teamId);
		return new TeamSnapshotDtos.CurrentSnapshot(teamId, playerId, team.getTeamVersion(),
				team.getRulesVersion(), snapshotMembers(team));
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public TeamSnapshotDtos.TeamSnapshot snapshot(UUID playerId, UUID teamId, UUID encounterId,
			long expectedTeamVersion, String rulesVersion) {
		Team team = team(playerId, teamId);
		if (team.getTeamVersion() != expectedTeamVersion || !team.getRulesVersion().equals(rulesVersion)) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "The team has changed or is invalid");
		}
		return new TeamSnapshotDtos.TeamSnapshot(encounterId, teamId, playerId, team.getTeamVersion(),
				team.getRulesVersion(), snapshotMembers(team));
	}

	private List<TeamSnapshotDtos.MemberSnapshot> snapshotMembers(Team team) {
		if (!team.isValid()) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "The team is invalid");
		}
		List<TeamMember> teamMembers = members.findAllByTeam_IdOrderByPositionAsc(team.getId());
		List<UUID> monsterIds = teamMembers.stream().map(member -> member.getOwnedMonster().getId()).toList();
		List<OwnedMonster> currentOwnedMonsters = monsters.findAllById(monsterIds);
		validator.validateSnapshotMembership(team.getPlayerId(), monsterIds, currentOwnedMonsters);
		Map<UUID, OwnedMonster> ownedById = currentOwnedMonsters.stream()
				.collect(Collectors.toMap(OwnedMonster::getId, Function.identity()));
		return teamMembers.stream()
				.map(member -> TeamSnapshotDtos.MemberSnapshot.from(member.getPosition(),
						ownedById.get(member.getOwnedMonster().getId())))
				.toList();
	}

	private Team team(UUID playerId, UUID teamId) {
		return teams.findByIdAndPlayerId(teamId, playerId)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Team not found"));
	}

	private List<OwnedMonster> resolveMembers(UUID playerId, List<UUID> requestedIds) {
		List<UUID> validatedIds = validator.validateMonsterIds(requestedIds);
		Map<UUID, OwnedMonster> found = monsters.findAllById(validatedIds).stream()
				.collect(Collectors.toMap(OwnedMonster::getId, Function.identity()));
		if (found.size() != validatedIds.size()) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "One or more monsters were not found");
		}
		List<OwnedMonster> resolved = validatedIds.stream().map(found::get).toList();
		validator.validateOwnership(playerId, resolved);
		return resolved;
	}

	private List<TeamMember> toMembers(Team team, List<OwnedMonster> ownedMonsters) {
		return java.util.stream.IntStream.range(0, ownedMonsters.size())
				.mapToObj(index -> new TeamMember(team, ownedMonsters.get(index), index + 1)).toList();
	}

	private TeamDtos.TeamView view(Team team) {
		return TeamDtos.TeamView.from(team, members.findAllByTeam_IdOrderByPositionAsc(team.getId()));
	}

	private OffsetDateTime now() {
		return OffsetDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);
	}
}
