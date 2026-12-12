package it.unipi.monstertamers.collectionservice.collection;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import it.unipi.monstertamers.collectionservice.security.ActingPlayer;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.JsonNode;

@RestController
public class MonsterGrantController {
	private final MonsterGrantService grants;

	public MonsterGrantController(MonsterGrantService grants) {
		this.grants = grants;
	}

	@PostMapping("/internal/players/{playerId}/monsters/grant")
	public ResponseEntity<MonsterGrantService.Receipt> grant(@PathVariable UUID playerId, @RequestBody JsonNode body,
			@AuthenticationPrincipal Jwt caller) {
		ActingPlayer.require(caller, playerId);
		if (!body.isObject() || body.size() != 2 || !body.path("speciesId").isString()
				|| !body.path("idempotencyKey").isString()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Expected speciesId and idempotencyKey");
		}
		String key = body.get("idempotencyKey").stringValue();
		String rawId = body.get("speciesId").stringValue();
		UUID speciesId = UUID.fromString(rawId);
		if (!speciesId.toString().equalsIgnoreCase(rawId) || key.isBlank() || key.codePointCount(0, key.length()) > 255
				|| key.codePoints().anyMatch(c -> Character.isISOControl(c) || Character.getType(c) == Character.SURROGATE)) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid speciesId or idempotencyKey");
		}
		var result = grants.grant(playerId, speciesId, key);
		return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.receipt());
	}
}
