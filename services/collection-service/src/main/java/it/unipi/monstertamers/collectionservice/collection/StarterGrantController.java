package it.unipi.monstertamers.collectionservice.collection;

import java.util.Set;
import java.util.UUID;

import tools.jackson.databind.JsonNode;
import it.unipi.monstertamers.collectionservice.api.InputPolicy;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/internal/v1/players/{playerId}/starter-grant")
public class StarterGrantController {
	private static final Set<String> REQUEST_FIELDS = Set.of("grantId", "rulesVersion", "starterPolicyDigest");
	private final StarterGrantService grants;

	public StarterGrantController(StarterGrantService grants) {
		this.grants = grants;
	}

	@PutMapping
	public ResponseEntity<StarterGrantDtos.Receipt> grant(@PathVariable UUID playerId, @RequestBody JsonNode body) {
		StarterGrantDtos.StarterRequest request = parseRequest(body);
		StarterGrantService.GrantResult result = grants.grant(playerId, request);
		return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.receipt());
	}

	private static StarterGrantDtos.StarterRequest parseRequest(JsonNode body) {
		if (body == null || !body.isObject() || body.size() != REQUEST_FIELDS.size()
				|| !body.properties().stream().map(java.util.Map.Entry::getKey).collect(java.util.stream.Collectors.toSet())
						.equals(REQUEST_FIELDS)) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Starter grant requires exactly grantId, rulesVersion, and starterPolicyDigest");
		}
		JsonNode grantId = body.get("grantId");
		JsonNode rulesVersion = body.get("rulesVersion");
		JsonNode digest = body.get("starterPolicyDigest");
		if (!grantId.isString() || !rulesVersion.isString() || !digest.isString()
				|| !InputPolicy.validVersion(rulesVersion.stringValue())
				|| !digest.stringValue().matches("[0-9a-f]{64}")) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Starter grant fields are malformed");
		}
		return new StarterGrantDtos.StarterRequest(InputPolicy.uuid(grantId.stringValue()),
				rulesVersion.stringValue(), digest.stringValue());
	}
}
