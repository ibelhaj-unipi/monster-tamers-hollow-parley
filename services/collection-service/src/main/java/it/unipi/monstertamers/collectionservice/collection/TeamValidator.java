package it.unipi.monstertamers.collectionservice.collection;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import it.unipi.monstertamers.collectionservice.config.TeamLimits;
import it.unipi.monstertamers.collectionservice.api.InputPolicy;
import it.unipi.monstertamers.collectionservice.persistence.OwnedMonster;

@Component
public class TeamValidator {
	private final TeamLimits limits;
	private final Pattern namePattern;

	public TeamValidator(TeamLimits limits) {
		this.limits = limits;
		try {
			this.namePattern = Pattern.compile(limits.namePattern());
		}
		catch (PatternSyntaxException exception) {
			throw new IllegalArgumentException("collection.team.name-pattern must be a valid regular expression", exception);
		}
	}

	public String validateName(String name) {
		if (name == null) throw invalid("A team name is required");
		if (!InputPolicy.printable(name)) throw invalid("Invalid characters in team name");
		String normalized = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFC).strip();
		if (normalized.isEmpty() || normalized.codePointCount(0, normalized.length()) > limits.maxNameLength()
				|| !namePattern.matcher(normalized).matches()) {
			throw invalid("Team name does not meet the configured length or character rules");
		}
		return normalized;
	}

	public List<UUID> validateMonsterIds(List<UUID> monsterIds) {
		if (monsterIds == null || monsterIds.isEmpty() || monsterIds.size() > limits.maxMembers()) {
			throw invalid("A team must contain between 1 and " + limits.maxMembers() + " monsters");
		}
		if (monsterIds.stream().anyMatch(id -> id == null)) throw invalid("Monster ids must be UUIDs");
		Set<UUID> distinct = new HashSet<>(monsterIds);
		if (distinct.size() != monsterIds.size()) throw invalid("A monster cannot appear more than once in a team");
		return List.copyOf(monsterIds);
	}

	public void validateOwnership(UUID callerId, List<OwnedMonster> monsters) {
		if (monsters.stream().anyMatch(monster -> !monster.getPlayerId().equals(callerId))) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Every monster must belong to the caller");
		}
	}

	public void validateSnapshotMembership(UUID playerId, List<UUID> monsterIds, List<OwnedMonster> monsters) {
		Set<UUID> distinctIds = new HashSet<>(monsterIds);
		boolean invalidSize = monsterIds.isEmpty() || monsterIds.size() > limits.maxMembers();
		boolean invalidMembership = distinctIds.size() != monsterIds.size() || monsters.size() != monsterIds.size()
				|| monsters.stream().anyMatch(monster -> !monster.getPlayerId().equals(playerId)
						|| !distinctIds.contains(monster.getId()));
		if (invalidSize || invalidMembership) {
			throw new ResponseStatusException(HttpStatus.CONFLICT,
					"The team membership is no longer valid for this player");
		}
	}

	private static ResponseStatusException invalid(String message) {
		return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
	}
}
