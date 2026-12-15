package it.unipi.monstertamers.encounterservice.api;

import java.net.URI;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;

import it.unipi.monstertamers.encounterservice.service.EncounterService;
import it.unipi.monstertamers.encounterservice.service.HistoryService;
import it.unipi.monstertamers.encounterservice.service.IdentityService;
import it.unipi.monstertamers.encounterservice.service.OperationView;
import tools.jackson.databind.JsonNode;

@RestController
public class EncounterController {

	private static final Set<String> FIELDS = Set.of("sightingId", "expectedSightingVersion", "teamId", "expectedTeamVersion",
			"rulesVersion");

	private final IdentityService identity;
	private final EncounterService encounters;
	private final HistoryService history;

	public EncounterController(IdentityService identity, EncounterService encounters, HistoryService history) {
		this.identity = identity;
		this.encounters = encounters;
		this.history = history;
	}

	/** No stats, results or reward inputs are accepted; the backend resolves and records the result. */
	@PostMapping(path = "/api/v1/encounters", consumes = "application/json")
	public ResponseEntity<OperationView> start(@AuthenticationPrincipal Jwt jwt,
			@RequestHeader("Idempotency-Key") String key, @RequestBody String body, HttpServletRequest request) {
		RequestParser parser = RequestParser.parse(body, FIELDS);
		var command = new EncounterService.AdmitRequest(parser.uuid("sightingId"),
				parser.integer("expectedSightingVersion"), parser.uuid("teamId"), parser.string("expectedTeamVersion"),
				parser.string("rulesVersion"));
		var player = identity.resolve(jwt.getIssuer().toString(), jwt.getSubject(), request.getHeader("Authorization"));
		OperationView operation = encounters.admit(player, key, command);
		return ResponseEntity.accepted()
			.location(URI.create("/api/v1/encounter-operations/" + operation.operationId()))
			.body(operation);
	}

	@GetMapping("/api/v1/encounter-operations/{operationId}")
	public OperationView operation(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID operationId,
			HttpServletRequest request) {
		var player = identity.resolve(jwt.getIssuer().toString(), jwt.getSubject(), request.getHeader("Authorization"));
		return encounters.operation(player, operationId);
	}

	@GetMapping("/api/v1/encounters")
	public JsonNode list(@AuthenticationPrincipal Jwt jwt, @RequestParam("limit") int limit,
			@RequestParam(name = "cursor", required = false) String cursor, HttpServletRequest request) {
		var player = identity.resolve(jwt.getIssuer().toString(), jwt.getSubject(), request.getHeader("Authorization"));
		return history.list(player, limit, cursor);
	}

	@GetMapping("/api/v1/encounters/{encounterId}")
	public JsonNode detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID encounterId,
			HttpServletRequest request) {
		var player = identity.resolve(jwt.getIssuer().toString(), jwt.getSubject(), request.getHeader("Authorization"));
		return history.detail(player, encounterId);
	}

}
