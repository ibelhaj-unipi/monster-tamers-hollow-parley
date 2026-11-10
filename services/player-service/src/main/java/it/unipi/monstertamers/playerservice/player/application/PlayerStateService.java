package it.unipi.monstertamers.playerservice.player.application;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import it.unipi.monstertamers.playerservice.player.api.PlayerStateResponse;
import it.unipi.monstertamers.playerservice.player.domain.Charter;
import it.unipi.monstertamers.playerservice.player.persistence.PlayerRepository;
import it.unipi.monstertamers.playerservice.player.persistence.PlayerStateRepository;

@Service
public class PlayerStateService {
    private final PlayerRepository players;
    private final PlayerStateRepository states;
    public PlayerStateService(PlayerRepository players, PlayerStateRepository states) {
        this.players = players; this.states = states;
    }
    public PlayerStateResponse read(String issuer, String subject) {
        var player = players.findByOidcIdentity(issuer, subject)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND"));
        return states.find(player.playerId())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND"));
    }
    @Transactional
    public Selection select(String issuer, String subject, Charter charter) {
        var player = players.findByOidcIdentity(issuer, subject)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND"));
        states.initialize(player.playerId());
        boolean created = states.selectCharter(player.playerId(), charter);
        var state = states.find(player.playerId()).orElseThrow();
        if (state.charter() != charter)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "CHARTER_ALREADY_SELECTED");
        return new Selection(created, state);
    }
    public record Selection(boolean created, PlayerStateResponse state) { }
}
