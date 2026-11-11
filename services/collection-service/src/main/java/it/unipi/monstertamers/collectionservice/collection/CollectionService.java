package it.unipi.monstertamers.collectionservice.collection;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import it.unipi.monstertamers.collectionservice.config.TeamLimits;
import it.unipi.monstertamers.collectionservice.persistence.*;

@Service
public class CollectionService {
	private final SpeciesRepository species;
	private final OwnedMonsterRepository owned;
	private final TeamRepository teams;
	private final TeamMemberRepository members;
	private final TeamLimits limits;

	public CollectionService(SpeciesRepository species, OwnedMonsterRepository owned, TeamRepository teams, TeamMemberRepository members, TeamLimits limits) {
		this.species = species; this.owned = owned; this.teams = teams; this.members = members; this.limits = limits;
	}

	@Transactional(readOnly = true)
	public org.springframework.data.domain.Page<CollectionDtos.SpeciesView> catalogue(int page, int size) {
		return species.findAll(PageRequest.of(page, size, Sort.by("name").ascending())).map(CollectionDtos.SpeciesView::from);
	}

	@Transactional(readOnly = true)
	public CollectionDtos.SpeciesView species(UUID id) {
		return species.findById(id).map(CollectionDtos.SpeciesView::from)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Species not found"));
	}

	@Transactional(readOnly = true)
	public Species speciesEntity(UUID id) {
		return species.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Species not found"));
	}

	@Transactional(readOnly = true)
	public List<CollectionDtos.MonsterView> collection(UUID playerId) { return owned.findAllByPlayerIdOrderByObtainedAtAsc(playerId).stream().map(CollectionDtos.MonsterView::from).toList(); }

	@Transactional
	public CollectionDtos.TeamView setTeam(UUID playerId, CollectionDtos.TeamRequest request) {
		if (request.monsterIds().size() > limits.maxSize() || request.monsterIds().stream().distinct().count() != request.monsterIds().size()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Team size exceeds its limit or contains duplicates");
		}
		List<OwnedMonster> selected = request.monsterIds().stream().map(id -> owned.findByIdAndPlayerId(id, playerId)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Every team member must be owned by the player"))).toList();
		OffsetDateTime now = OffsetDateTime.now();
		Team team = teams.findByPlayerId(playerId).orElseGet(() -> new Team(UUID.randomUUID(), playerId, request.name(), now, now));
		team.rename(request.name(), now);
		team = teams.saveAndFlush(team);
		members.deleteAllByTeam_Id(team.getId());
		int position = 1;
		for (OwnedMonster monster : selected) members.save(new TeamMember(team, monster, position++));
		return teamView(team, members.findAllByTeam_IdOrderByPositionAsc(team.getId()));
	}

	@Transactional(readOnly = true)
	public CollectionDtos.TeamView team(UUID playerId) {
		Team team = teams.findByPlayerId(playerId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
		return teamView(team, members.findAllByTeam_IdOrderByPositionAsc(team.getId()));
	}

	@Transactional(readOnly = true)
	public CollectionDtos.TeamView authorizedSnapshot(UUID playerId) { return team(playerId); }

	@Transactional
	public CollectionDtos.MonsterView grant(UUID playerId, CollectionDtos.GrantRequest request) {
		var existing = owned.findAllByPlayerIdOrderByObtainedAtAsc(playerId).stream()
				.filter(m -> request.sourceReference().equals(m.getSourceReference())).findFirst();
		if (existing.isPresent()) return CollectionDtos.MonsterView.from(existing.get());
		Species selected = species.findById(request.speciesId()).orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown species"));
		OwnedMonster monster = new OwnedMonster(UUID.randomUUID(), playerId, selected, null, 0, OffsetDateTime.now(), ObtainedSource.REWARD, request.sourceReference());
		return CollectionDtos.MonsterView.from(owned.saveAndFlush(monster));
	}

	private CollectionDtos.TeamView teamView(Team team, List<TeamMember> entries) {
		return new CollectionDtos.TeamView(team.getId(), team.getName(), entries.stream().map(TeamMember::getOwnedMonster).map(CollectionDtos.MonsterView::from).toList());
	}
}
