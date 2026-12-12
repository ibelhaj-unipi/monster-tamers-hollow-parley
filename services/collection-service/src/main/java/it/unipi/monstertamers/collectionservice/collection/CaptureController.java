package it.unipi.monstertamers.collectionservice.collection;

import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import it.unipi.monstertamers.collectionservice.api.ApiErrorWriter;
import it.unipi.monstertamers.collectionservice.security.ActingPlayer;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/internal/v1/encounter-captures/{encounterId}")
public class CaptureController {
	private final CaptureSettlementService captures;
	private final ApiErrorWriter errors;
	private final String playerClient;
	private final String playerSubject;

	public CaptureController(CaptureSettlementService captures, ApiErrorWriter errors,
			@Value("${collection.security.receipt-caller-azp:}") String playerClient,
			@Value("${collection.security.receipt-caller-sub:}") String playerSubject) {
		this.captures = captures;
		this.errors = errors;
		this.playerClient = playerClient;
		this.playerSubject = playerSubject;
	}

	@PutMapping
	public ResponseEntity<?> settle(@PathVariable UUID encounterId, @RequestBody JsonNode body,
			@AuthenticationPrincipal Jwt caller, HttpServletRequest request) {
		var command = CaptureSettlementService.Command.parse(encounterId, body);
		ActingPlayer.require(caller, command.playerId());
		var result = captures.settle(command);
		if (result.has("error")) {
			String code = result.get("error").stringValue();
			HttpStatus status = switch (code) {
				case "UNKNOWN_SPECIES" -> HttpStatus.UNPROCESSABLE_CONTENT;
				case "INVALID_REQUEST" -> HttpStatus.BAD_REQUEST;
				default -> HttpStatus.CONFLICT;
			};
			boolean gap = "SEQUENCE_GAP".equals(code);
			return ResponseEntity.status(status).body(errors.error(request, code,
					gap ? "An earlier result must settle first." : "The capture command was rejected.", gap));
		}
		return ResponseEntity.status(result.get("created").booleanValue() ? HttpStatus.CREATED : HttpStatus.OK)
				.body(result.get("receipt"));
	}

	@GetMapping
	public JsonNode receipt(@PathVariable UUID encounterId, @AuthenticationPrincipal Jwt caller) {
		// Player's verifier has a dedicated read-only service token. Encounter is player-bound.
		if (playerClient.equals(caller.getClaimAsString("azp")) && playerSubject.equals(caller.getSubject())
				&& !caller.hasClaim("player_id")) {
			return captures.receipt(encounterId);
		}
		if (!caller.hasClaim("player_id")) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Player binding required");
		}
		var receipt = captures.receipt(encounterId);
		ActingPlayer.require(caller, UUID.fromString(receipt.get("playerId").stringValue()));
		return receipt;
	}
}
