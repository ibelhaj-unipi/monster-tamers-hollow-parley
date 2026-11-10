package it.unipi.monstertamers.playerservice.player.application;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import it.unipi.monstertamers.playerservice.player.persistence.PlayerStateRepository;

import it.unipi.monstertamers.playerservice.player.api.PlayerProfileResponse;
import it.unipi.monstertamers.playerservice.player.persistence.PlayerRepository;

@Service
public class PlayerProfileService {

	private final PlayerRepository playerRepository;
	private final PlayerStateRepository states;

	public PlayerProfileService(PlayerRepository playerRepository, PlayerStateRepository states) {
		this.states = states;
		this.playerRepository = playerRepository;
	}

	@Transactional
	public PlayerProfileResponse provision(String issuer, String subject) {
		var player = playerRepository.createOrGet(issuer, subject, null);
		states.initialize(player.playerId());
		return new PlayerProfileResponse(player.playerId(), player.displayName());
	}
}