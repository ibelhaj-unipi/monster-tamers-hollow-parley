package it.unipi.monstertamers.playerservice.player.api;

import java.util.Map;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import it.unipi.monstertamers.playerservice.player.application.PlayerStateService;
import it.unipi.monstertamers.playerservice.player.domain.Charter;

@RestController
@RequestMapping("/api/v1/players/me")
public class PlayerStateController {
    private final PlayerStateService service;
    public PlayerStateController(PlayerStateService service) { this.service = service; }
    @GetMapping("/state")
    public PlayerStateResponse state(@AuthenticationPrincipal Jwt jwt) {
        return service.read(jwt.getIssuer().toString(), jwt.getSubject());
    }
    @PutMapping("/charter")
    public ResponseEntity<PlayerStateResponse> select(@AuthenticationPrincipal Jwt jwt,
            @RequestBody Map<String, Object> request) {
        if (request == null || request.size() != 1 || !(request.get("charter") instanceof String value))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "INVALID_REQUEST");
        Charter charter;
        try { charter = Charter.valueOf(value); }
        catch (IllegalArgumentException error) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "INVALID_REQUEST"); }
        var selection = service.select(jwt.getIssuer().toString(), jwt.getSubject(), charter);
        return selection.created() ? ResponseEntity.created(URI.create("/api/v1/players/me/charter")).body(selection.state())
            : ResponseEntity.ok(selection.state());
    }
}
