package it.unipi.monstertamers.encounterservice.api;

import java.net.URI;
import java.util.Set;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;

import it.unipi.monstertamers.encounterservice.service.IdentityService;
import it.unipi.monstertamers.encounterservice.service.SightingService;

@RestController
@RequestMapping("/api/v1/sightings/me")
public class SightingController {

	private static final Set<String> FIELDS = Set.of("tier", "rulesVersion");

	private final IdentityService identity;
	private final SightingService sightings;

	public SightingController(IdentityService identity, SightingService sightings) {
		this.identity = identity;
		this.sightings = sightings;
	}

	/** Never generates a sighting. */
	@GetMapping
	public ResponseEntity<SightingService.PublicSighting> current(@AuthenticationPrincipal Jwt jwt,
			HttpServletRequest request) {
		var player = identity.resolve(jwt.getIssuer().toString(), jwt.getSubject(), request.getHeader("Authorization"));
		return ResponseEntity.ok(sightings.open(player).orElseThrow(ApiException::notFound));
	}

	@PostMapping(consumes = "application/json")
	public ResponseEntity<SightingService.PublicSighting> request(@AuthenticationPrincipal Jwt jwt,
			@RequestHeader("Idempotency-Key") String key, @RequestBody String body, HttpServletRequest request) {
		RequestParser parser = RequestParser.parse(body, FIELDS);
		int tier = parser.integer("tier");
		String rulesVersion = parser.string("rulesVersion");
		var player = identity.resolve(jwt.getIssuer().toString(), jwt.getSubject(), request.getHeader("Authorization"));
		var created = sightings.request(player, key, tier, rulesVersion);
		ResponseEntity.BodyBuilder response = created.created() ? ResponseEntity.created(location())
				: ResponseEntity.ok().location(location());
		return response.body(created.sighting());
	}

	private static URI location() {
		return URI.create("/api/v1/sightings/me");
	}

}
