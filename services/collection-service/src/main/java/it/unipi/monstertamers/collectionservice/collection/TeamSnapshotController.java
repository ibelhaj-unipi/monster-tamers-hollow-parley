package it.unipi.monstertamers.collectionservice.collection;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

import it.unipi.monstertamers.collectionservice.security.ActingPlayer;

@RestController
public class TeamSnapshotController {
	private final TeamService teams;
	private final AdmissionSnapshotService admissions;

	public TeamSnapshotController(TeamService teams, AdmissionSnapshotService admissions) {
		this.teams = teams;
		this.admissions = admissions;
	}

	@GetMapping("/internal/players/{playerId}/teams/{teamId}/snapshot")
	public TeamSnapshotDtos.CurrentSnapshot current(@PathVariable UUID playerId, @PathVariable UUID teamId,
			@AuthenticationPrincipal Jwt caller) {
		ActingPlayer.require(caller, playerId);
		return teams.currentSnapshot(playerId, teamId);
	}

	@PostMapping("/internal/v1/team-snapshots")
	public ResponseEntity<AdmissionSnapshotService.Snapshot> create(@RequestBody JsonNode body,
			@AuthenticationPrincipal Jwt caller) {
		if (body == null || !body.isObject() || body.size() != 5 || !body.has("encounterId")
				|| !body.has("playerId") || !body.has("teamId") || !body.has("expectedTeamVersion")
				|| !body.has("rulesVersion")) {
			throw invalid("encounterId, playerId, teamId, expectedTeamVersion, and rulesVersion are required");
		}
		UUID encounterId = uuid(body.get("encounterId"));
		UUID playerId = uuid(body.get("playerId"));
		ActingPlayer.require(caller, playerId);
		UUID teamId = uuid(body.get("teamId"));
		JsonNode versionValue = body.get("expectedTeamVersion");
		if (!(versionValue.isString() || versionValue.isIntegralNumber())
				|| !versionValue.asString().matches("0|[1-9][0-9]{0,18}")) {
			throw invalid("expectedTeamVersion must be a nonnegative integer");
		}
		JsonNode rulesVersionValue = body.get("rulesVersion");
		if (!rulesVersionValue.isString() || rulesVersionValue.stringValue().isBlank()) {
			throw invalid("rulesVersion must be a nonblank string");
		}
		var result = admissions.admit(playerId, teamId, encounterId, Long.parseLong(versionValue.asString()),
				rulesVersionValue.stringValue());
		return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.snapshot());
	}

	private static UUID uuid(JsonNode value) {
		if (value == null || !value.isString()) throw invalid("Snapshot identifiers must be UUID strings");
		try {
			UUID parsed = UUID.fromString(value.stringValue());
			if (!parsed.toString().equalsIgnoreCase(value.stringValue())) throw invalid("Snapshot identifiers must be UUID strings");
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
