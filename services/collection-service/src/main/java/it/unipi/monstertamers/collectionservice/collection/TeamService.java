package it.unipi.monstertamers.collectionservice.collection;

import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import it.unipi.monstertamers.collectionservice.persistence.OwnedMonster;
import it.unipi.monstertamers.collectionservice.persistence.OwnedMonsterRepository;
import it.unipi.monstertamers.collectionservice.persistence.Team;
import it.unipi.monstertamers.collectionservice.persistence.TeamMember;
import it.unipi.monstertamers.collectionservice.persistence.TeamMemberRepository;
import it.unipi.monstertamers.collectionservice.persistence.TeamRepository;

@Service
public class TeamService {
    private final TeamRepository teams;
    private final TeamMemberRepository members;
    private final OwnedMonsterRepository monsters;

    public TeamService(TeamRepository teams, TeamMemberRepository members, OwnedMonsterRepository monsters) {
        this.teams = teams;
        this.members = members;
        this.monsters = monsters;
    }

    @Transactional(readOnly = true)
    public TeamDtos.TeamView get(UUID playerId) {
        Team team = teams.findByPlayerId(playerId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return TeamDtos.TeamView.from(team, members.findAllByTeam_IdOrderByPositionAsc(team.getId()));
    }

    @Transactional
    public TeamDtos.TeamView save(UUID playerId, TeamDtos.SaveTeamRequest request) {
        if (request == null || request.expectedTeamVersion() == null || request.expectedTeamVersion() < 0
                || request.speciesIds() == null || request.speciesIds().size() > 3
                || request.speciesIds().stream().anyMatch(id -> id == null)
                || new HashSet<>(request.speciesIds()).size() != request.speciesIds().size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "INVALID_TEAM");
        }
        Team team = teams.findByPlayerId(playerId).orElseGet(() -> new Team(UUID.randomUUID(), playerId,
                "Active", OffsetDateTime.now(), OffsetDateTime.now()));
        if (team.getTeamVersion() != request.expectedTeamVersion()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "STALE_TEAM_VERSION");
        }
        List<OwnedMonster> owned = request.speciesIds().stream()
                .map(id -> monsters.findByPlayerIdAndSpeciesId(playerId, id)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "SPECIES_NOT_OWNED")))
                .toList();
        team.saveMembers(owned, OffsetDateTime.now());
        teams.saveAndFlush(team);
        members.deleteAllByTeam_Id(team.getId());
        for (int i = 0; i < owned.size(); i++) members.save(new TeamMember(team, owned.get(i), i + 1));
        return TeamDtos.TeamView.from(team, owned.stream().map(monster -> new TeamMember(team, monster,
                owned.indexOf(monster) + 1)).toList());
    }
}
