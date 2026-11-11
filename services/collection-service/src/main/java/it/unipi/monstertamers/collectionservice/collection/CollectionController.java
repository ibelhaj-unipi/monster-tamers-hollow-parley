package it.unipi.monstertamers.collectionservice.collection;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class CollectionController {
	private final CollectionService service;
	public CollectionController(CollectionService service) { this.service = service; }

	@GetMapping("/species")
	public List<CollectionDtos.SpeciesView> species() { return service.catalogue(); }

	@GetMapping("/me/monsters")
	public List<CollectionDtos.MonsterView> myCollection(@AuthenticationPrincipal Jwt jwt) { return service.collection(playerId(jwt)); }

	@GetMapping("/me/team")
	public CollectionDtos.TeamView myTeam(@AuthenticationPrincipal Jwt jwt) { return service.team(playerId(jwt)); }

	@PutMapping("/me/team")
	public CollectionDtos.TeamView setTeam(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CollectionDtos.TeamRequest request) {
		return service.setTeam(playerId(jwt), request);
	}

	@GetMapping("/internal/players/{playerId}/team")
	public CollectionDtos.TeamView teamSnapshot(@PathVariable UUID playerId) { return service.authorizedSnapshot(playerId); }

	@PostMapping("/internal/players/{playerId}/monsters")
	public CollectionDtos.MonsterView grant(@PathVariable UUID playerId, @Valid @RequestBody CollectionDtos.GrantRequest request) {
		return service.grant(playerId, request);
	}

	private UUID playerId(Jwt jwt) {
		Object claim = jwt.getClaims().get("player_id");
		if (!(claim instanceof String value)) throw new org.springframework.security.oauth2.server.resource.InvalidBearerTokenException("A player_id claim is required");
		try { return UUID.fromString(value); }
		catch (IllegalArgumentException exception) { throw new org.springframework.security.oauth2.server.resource.InvalidBearerTokenException("A valid player_id claim is required"); }
	}
}
