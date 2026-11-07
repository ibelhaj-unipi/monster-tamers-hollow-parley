package it.unipi.monstertamers.playerservice.player.api;

import java.net.URI;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import it.unipi.monstertamers.playerservice.player.application.PlayerProfileService;

@RestController
@RequestMapping("/api/v1/players")
public class PlayerProfileController {

	private static final URI SELF_PROFILE_URI = URI.create("/api/v1/players/me");

	private final PlayerProfileService playerProfileService;

	public PlayerProfileController(PlayerProfileService playerProfileService) {
		this.playerProfileService = playerProfileService;
	}

	@PostMapping("/me")
	public ResponseEntity<PlayerProfileResponse> provisionSelfProfile(@AuthenticationPrincipal Jwt jwt) {
		PlayerProfileResponse profile = playerProfileService.provision(
				jwt.getIssuer().toString(), jwt.getSubject());
		return ResponseEntity.created(SELF_PROFILE_URI).body(profile);
	}
}