package it.unipi.monstertamers.collectionservice.collection;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import it.unipi.monstertamers.collectionservice.persistence.OwnedMonster;
import it.unipi.monstertamers.collectionservice.persistence.Team;
import it.unipi.monstertamers.collectionservice.persistence.TeamMember;

public final class TeamDtos {
    private TeamDtos() { }
    public record SaveTeamRequest(Long expectedTeamVersion, List<UUID> speciesIds) { }
    public record TeamMemberView(int position, UUID speciesId, String nickname, int bond,
                                 PersonalCollectionDtos.MonsterView monster) {
        static TeamMemberView from(TeamMember member) {
            OwnedMonster monster = member.getOwnedMonster();
            return new TeamMemberView(member.getPosition(), monster.getSpecies().getId(), monster.getNickname(),
                    monster.getBond(), PersonalCollectionDtos.MonsterView.from(monster));
        }
    }
    public record TeamView(UUID teamId, long teamVersion, String rulesVersion, boolean valid,
                           List<String> validationCodes, List<TeamMemberView> members,
                           OffsetDateTime updatedAt) {
        static TeamView from(Team team, List<TeamMember> members) {
            return new TeamView(team.getId(), team.getTeamVersion(), team.getRulesVersion(), team.isValid(),
                    List.of(team.getValidationCodes()), members.stream().map(TeamMemberView::from).toList(), team.getUpdatedAt());
        }
    }
}
