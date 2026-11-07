package it.unipi.monstertamers.playerservice.player.application;

import org.springframework.stereotype.Service;

import it.unipi.monstertamers.playerservice.player.api.PlayerProfileResponse;
import it.unipi.monstertamers.playerservice.player.persistence.PlayerRepository;

@Service
public class PlayerProfileService {

	private final PlayerRepository playerRepository;

	public PlayerProfileService(PlayerRepository playerRepository) {
		this.playerRepository = playerRepository;
	}

	public PlayerProfileResponse provision(String issuer, String subject) {
		var player = playerRepository.createOrGet(issuer, subject, null);
		return new PlayerProfileResponse(player.playerId(), player.displayName());
	}
}