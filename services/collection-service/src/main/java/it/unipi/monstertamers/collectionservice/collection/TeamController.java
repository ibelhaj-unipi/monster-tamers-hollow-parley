package it.unipi.monstertamers.collectionservice.collection;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

import it.unipi.monstertamers.collectionservice.security.PlayerIdentityResolver;

@RestController
@RequestMapping("/api/v1/teams")
public class TeamController {
	private final PlayerIdentityResolver identities;
	private final TeamService teams;

	public TeamController(PlayerIdentityResolver identities, TeamService teams) {
		this.identities = identities;
		this.teams = teams;
	}

	@PostMapping
	public ResponseEntity<TeamDtos.TeamView> create(@AuthenticationPrincipal Jwt caller, @RequestBody JsonNode body) {
		if (body == null || !body.isObject() || body.size() != 2 || !body.has("name") || !body.has("monsterIds")) {
			throw invalid("A team name and monsterIds list are required");
		}
		String name = text(body.get("name"), "Team name must be a string");
		List<UUID> monsterIds = uuids(body.get("monsterIds"));
		TeamDtos.TeamView created = teams.create(identities.resolve(caller), name, monsterIds);
		return ResponseEntity.created(URI.create("/api/v1/teams/" + created.teamId())).body(created);
	}

	@GetMapping
	public TeamDtos.TeamList list(@AuthenticationPrincipal Jwt caller) {
		return teams.list(identities.resolve(caller));
	}

	@GetMapping("/{teamId}")
	public TeamDtos.TeamView get(@AuthenticationPrincipal Jwt caller, @PathVariable UUID teamId) {
		return teams.get(identities.resolve(caller), teamId);
	}

	@PutMapping("/{teamId}")
	public TeamDtos.TeamView update(@AuthenticationPrincipal Jwt caller, @PathVariable UUID teamId,
			@RequestBody JsonNode body) {
		if (body == null || !body.isObject() || body.isEmpty()) {
			throw invalid("Provide a team name, monsterIds list, or both");
		}
		for (var property : body.properties()) {
			if (!property.getKey().equals("name") && !property.getKey().equals("monsterIds")) {
				throw invalid("Only the name and monsterIds fields may be changed");
			}
		}
		boolean updateName = body.has("name");
		boolean updateMembers = body.has("monsterIds");
		String name = updateName ? text(body.get("name"), "Team name must be a string") : null;
		List<UUID> monsterIds = updateMembers ? uuids(body.get("monsterIds")) : null;
		return teams.update(identities.resolve(caller), teamId, name, updateName, monsterIds, updateMembers);
	}

	@DeleteMapping("/{teamId}")
	public ResponseEntity<Void> delete(@AuthenticationPrincipal Jwt caller, @PathVariable UUID teamId) {
		teams.delete(identities.resolve(caller), teamId);
		return ResponseEntity.noContent().build();
	}

	private static String text(JsonNode value, String message) {
		if (value == null || !value.isTextual()) throw invalid(message);
		return value.textValue();
	}

	private static List<UUID> uuids(JsonNode value) {
		if (value == null || !value.isArray()) throw invalid("monsterIds must be an array of UUID strings");
		List<UUID> result = new ArrayList<>();
		for (JsonNode item : value) {
			if (!item.isTextual()) throw invalid("monsterIds must contain UUID strings");
			try {
				result.add(UUID.fromString(item.textValue()));
			}
			catch (IllegalArgumentException exception) {
				throw invalid("monsterIds must contain UUID strings");
			}
		}
		return List.copyOf(result);
	}

	private static ResponseStatusException invalid(String message) {
		return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
	}
}
