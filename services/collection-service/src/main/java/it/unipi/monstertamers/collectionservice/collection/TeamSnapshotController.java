package it.unipi.monstertamers.collectionservice.collection;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

@RestController
public class TeamSnapshotController {
	private final TeamService teams;

	public TeamSnapshotController(TeamService teams) {
		this.teams = teams;
	}

	@GetMapping("/internal/players/{playerId}/teams/{teamId}/snapshot")
	public TeamSnapshotDtos.CurrentSnapshot current(@PathVariable UUID playerId, @PathVariable UUID teamId) {
		return teams.currentSnapshot(playerId, teamId);
	}

	@PostMapping("/internal/v1/team-snapshots")
	public ResponseEntity<TeamSnapshotDtos.TeamSnapshot> create(@RequestBody JsonNode body) {
		if (body == null || !body.isObject() || body.size() != 5 || !body.has("encounterId")
				|| !body.has("playerId") || !body.has("teamId") || !body.has("expectedTeamVersion")
				|| !body.has("rulesVersion")) {
			throw invalid("encounterId, playerId, teamId, expectedTeamVersion, and rulesVersion are required");
		}
		UUID encounterId = uuid(body.get("encounterId"));
		UUID playerId = uuid(body.get("playerId"));
		UUID teamId = uuid(body.get("teamId"));
		JsonNode versionValue = body.get("expectedTeamVersion");
		if (!versionValue.isIntegralNumber() || !versionValue.canConvertToLong() || versionValue.longValue() < 0) {
			throw invalid("expectedTeamVersion must be a nonnegative integer");
		}
		JsonNode rulesVersionValue = body.get("rulesVersion");
		if (!rulesVersionValue.isTextual() || rulesVersionValue.textValue().isBlank()) {
			throw invalid("rulesVersion must be a nonblank string");
		}
		var snapshot = teams.snapshot(playerId, teamId, encounterId, versionValue.longValue(), rulesVersionValue.textValue());
		return ResponseEntity.status(HttpStatus.CREATED).body(snapshot);
	}

	private static UUID uuid(JsonNode value) {
		if (value == null || !value.isTextual()) throw invalid("Snapshot identifiers must be UUID strings");
		try {
			UUID parsed = UUID.fromString(value.textValue());
			if (!parsed.toString().equalsIgnoreCase(value.textValue())) throw invalid("Snapshot identifiers must be UUID strings");
			return parsed;
		}
		catch (IllegalArgumentException exception) {
			throw invalid("Snapshot identifiers must be UUID strings");
		}
	}

	private static ResponseStatusException invalid(String message) {
		return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
	}
}
