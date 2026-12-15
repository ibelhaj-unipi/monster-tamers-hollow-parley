package it.unipi.monstertamers.collectionservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import it.unipi.monstertamers.collectionservice.collection.TeamService;
import it.unipi.monstertamers.collectionservice.collection.TeamPlayerWriteLock;
import it.unipi.monstertamers.collectionservice.collection.TeamValidator;
import it.unipi.monstertamers.collectionservice.config.TeamLimits;
import it.unipi.monstertamers.collectionservice.persistence.OwnedMonster;
import it.unipi.monstertamers.collectionservice.persistence.OwnedMonsterRepository;
import it.unipi.monstertamers.collectionservice.persistence.Team;
import it.unipi.monstertamers.collectionservice.persistence.TeamMember;
import it.unipi.monstertamers.collectionservice.persistence.TeamMemberRepository;
import it.unipi.monstertamers.collectionservice.persistence.TeamRepository;

class TeamServiceTests {
	private static final UUID PLAYER_ONE = UUID.fromString("30000000-0000-4000-8000-000000000001");
	private static final UUID PLAYER_TWO = UUID.fromString("30000000-0000-4000-8000-000000000002");
	private static final UUID MONSTER_ID = UUID.fromString("40000000-0000-4000-8000-000000000001");
	private static final UUID TEAM_ID = UUID.fromString("70000000-0000-4000-8000-000000000001");
	private static final UUID ENCOUNTER_ID = UUID.fromString("80000000-0000-4000-8000-000000000001");
	private final TeamRepository teams = mock(TeamRepository.class);
	private final TeamMemberRepository members = mock(TeamMemberRepository.class);
	private final OwnedMonsterRepository monsters = mock(OwnedMonsterRepository.class);
	private final TeamPlayerWriteLock playerWriteLock = mock(TeamPlayerWriteLock.class);
	private final TeamService service = new TeamService(teams, members, monsters,
			new TeamValidator(new TeamLimits(5, 3, 80, "^[\\p{L}\\p{N}][\\p{L}\\p{N} _'-]*$")),
			new TeamLimits(5, 3, 80, "^[\\p{L}\\p{N}][\\p{L}\\p{N} _'-]*$"),
			playerWriteLock,
			Clock.fixed(Instant.parse("2026-11-29T10:00:00.123456789Z"), ZoneOffset.UTC));

	@Test
	void createsMoreThanOneSavedTeamForTheSamePlayer() {
		OwnedMonster owned = ownedMonster(PLAYER_ONE);
		TeamMember member = mock(TeamMember.class);
		when(member.getOwnedMonster()).thenReturn(owned);
		when(monsters.findAllById(List.of(MONSTER_ID))).thenReturn(List.of(owned));
		when(teams.countByPlayerId(PLAYER_ONE)).thenReturn(0L, 1L);
		when(teams.saveAndFlush(any(Team.class))).thenAnswer(invocation -> invocation.getArgument(0));
		when(members.findAllByTeam_IdOrderByPositionAsc(any())).thenReturn(List.of(member));

		var first = service.create(PLAYER_ONE, "First Team", List.of(MONSTER_ID));
		var second = service.create(PLAYER_ONE, "Second Team", List.of(MONSTER_ID));

		assertThat(first.teamId()).isNotEqualTo(second.teamId());
		assertThat(first.name()).isEqualTo("First Team");
		assertThat(first.monsterIds()).containsExactly(MONSTER_ID);
		assertThat(first.valid()).isTrue();
		assertThat(first.validationCodes()).isEmpty();
		assertThat(first.createdAt().getNano()).isEqualTo(123_456_000);
		verify(teams, org.mockito.Mockito.times(2)).saveAndFlush(any(Team.class));
	}

	@Test
	void rejectsAMonsterOwnedByAnotherPlayer() {
		OwnedMonster foreignMonster = ownedMonster(PLAYER_TWO);
		when(monsters.findAllById(List.of(MONSTER_ID))).thenReturn(List.of(foreignMonster));

		assertStatus(HttpStatus.FORBIDDEN, () -> service.create(PLAYER_ONE, "Team", List.of(MONSTER_ID)));
		verify(teams, never()).saveAndFlush(any(Team.class));
	}

	@Test
	void returnsConflictWhenThePlayerReachedTheConfiguredTeamLimit() {
		OwnedMonster owned = ownedMonster(PLAYER_ONE);
		when(monsters.findAllById(List.of(MONSTER_ID))).thenReturn(List.of(owned));
		when(teams.countByPlayerId(PLAYER_ONE)).thenReturn(5L);

		assertStatus(HttpStatus.CONFLICT, () -> service.create(PLAYER_ONE, "Sixth Team", List.of(MONSTER_ID)));
		verify(teams, never()).saveAndFlush(any(Team.class));
	}

	@Test
	void rejectsDuplicateTeamNamesForTheSamePlayer() {
		OwnedMonster owned = ownedMonster(PLAYER_ONE);
		when(monsters.findAllById(List.of(MONSTER_ID))).thenReturn(List.of(owned));
		when(teams.countByPlayerId(PLAYER_ONE)).thenReturn(2L);
		when(teams.existsByPlayerIdAndNameIgnoreCase(PLAYER_ONE, "Moon Guard")).thenReturn(true);

		assertStatus(HttpStatus.CONFLICT, () -> service.create(PLAYER_ONE, "Moon Guard", List.of(MONSTER_ID)));
		verify(teams, never()).saveAndFlush(any(Team.class));
	}

	@Test
	void rejectsRepeatingAMonsterWithinOneTeam() {
		assertStatus(HttpStatus.BAD_REQUEST,
				() -> service.create(PLAYER_ONE, "Team", List.of(MONSTER_ID, MONSTER_ID)));
		verify(monsters, never()).findAllById(any());
	}

	@Test
	void returnsNotFoundForAnUnknownMonster() {
		when(monsters.findAllById(List.of(MONSTER_ID))).thenReturn(List.of());

		assertStatus(HttpStatus.NOT_FOUND, () -> service.create(PLAYER_ONE, "Team", List.of(MONSTER_ID)));
		verify(teams, never()).saveAndFlush(any(Team.class));
	}

	@Test
	void hidesAnotherPlayersTeamAsNotFound() {
		when(teams.findByIdAndPlayerId(TEAM_ID, PLAYER_ONE)).thenReturn(Optional.empty());

		assertStatus(HttpStatus.NOT_FOUND, () -> service.get(PLAYER_ONE, TEAM_ID));
		verify(teams).findByIdAndPlayerId(TEAM_ID, PLAYER_ONE);
	}

	@Test
	void rejectsSnapshotAfterAMonsterIsNoLongerOwned() {
		Team team = new Team(TEAM_ID, PLAYER_ONE, "Moon Guard", java.time.OffsetDateTime.now(),
				java.time.OffsetDateTime.now());
		team.markValid();
		OwnedMonster formerOwnedMonster = ownedMonster(PLAYER_ONE);
		TeamMember teamMember = mock(TeamMember.class);
		when(teamMember.getOwnedMonster()).thenReturn(formerOwnedMonster);
		when(teamMember.getPosition()).thenReturn(1);
		when(teams.findByIdAndPlayerId(TEAM_ID, PLAYER_ONE)).thenReturn(Optional.of(team));
		when(members.findAllByTeam_IdOrderByPositionAsc(TEAM_ID)).thenReturn(List.of(teamMember));
		when(monsters.findAllById(List.of(MONSTER_ID))).thenReturn(List.of());

		assertStatus(HttpStatus.CONFLICT, () -> service.currentSnapshot(PLAYER_ONE, TEAM_ID));
		assertStatus(HttpStatus.CONFLICT, () -> service.snapshot(PLAYER_ONE, TEAM_ID, ENCOUNTER_ID, 0, "v1.0"));
	}

	@Test
	void rejectsSnapshotWhenStoredMembershipExceedsTheConfiguredLimit() {
		List<UUID> monsterIds = List.of(MONSTER_ID,
				UUID.fromString("40000000-0000-4000-8000-000000000002"),
				UUID.fromString("40000000-0000-4000-8000-000000000003"),
				UUID.fromString("40000000-0000-4000-8000-000000000004"));
		Team team = new Team(TEAM_ID, PLAYER_ONE, "Moon Guard", java.time.OffsetDateTime.now(),
				java.time.OffsetDateTime.now());
		team.markValid();
		List<OwnedMonster> ownedMonsters = monsterIds.stream().map(id -> ownedMonster(id, PLAYER_ONE)).toList();
		List<TeamMember> teamMembers = ownedMonsters.stream().map(owned -> {
			TeamMember member = mock(TeamMember.class);
			when(member.getOwnedMonster()).thenReturn(owned);
			return member;
		}).toList();
		when(teams.findByIdAndPlayerId(TEAM_ID, PLAYER_ONE)).thenReturn(Optional.of(team));
		when(members.findAllByTeam_IdOrderByPositionAsc(TEAM_ID)).thenReturn(teamMembers);
		when(monsters.findAllById(monsterIds)).thenReturn(ownedMonsters);

		assertStatus(HttpStatus.CONFLICT, () -> service.snapshot(PLAYER_ONE, TEAM_ID, ENCOUNTER_ID, 0, "v1.0"));
	}

	private static OwnedMonster ownedMonster(UUID playerId) {
		return ownedMonster(MONSTER_ID, playerId);
	}

	private static OwnedMonster ownedMonster(UUID monsterId, UUID playerId) {
		OwnedMonster monster = mock(OwnedMonster.class);
		when(monster.getId()).thenReturn(monsterId);
		when(monster.getPlayerId()).thenReturn(playerId);
		return monster;
	}

	private static void assertStatus(HttpStatus status, org.assertj.core.api.ThrowableAssert.ThrowingCallable action) {
		assertThatThrownBy(action).isInstanceOf(ResponseStatusException.class)
				.isInstanceOfSatisfying(ResponseStatusException.class,
						exception -> assertThat(exception.getStatusCode()).isEqualTo(status));
	}
}
