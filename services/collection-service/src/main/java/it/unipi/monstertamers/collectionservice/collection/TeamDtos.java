package it.unipi.monstertamers.collectionservice.collection;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import it.unipi.monstertamers.collectionservice.persistence.Team;
import it.unipi.monstertamers.collectionservice.persistence.TeamMember;

public final class TeamDtos {
	private TeamDtos() { }

	public record TeamList(List<TeamView> items) { }

	public record TeamView(UUID teamId, String name, List<UUID> monsterIds, long teamVersion, boolean valid,
			List<String> validationCodes, String rulesVersion, OffsetDateTime createdAt, OffsetDateTime updatedAt) {
		public static TeamView from(Team team, List<TeamMember> members) {
			return new TeamView(team.getId(), team.getName(),
					members.stream().map(member -> member.getOwnedMonster().getId()).toList(),
					team.getTeamVersion(), team.isValid(), List.of(team.getValidationCodes()),
					team.getRulesVersion(), team.getCreatedAt(), team.getUpdatedAt());
		}
	}
}
