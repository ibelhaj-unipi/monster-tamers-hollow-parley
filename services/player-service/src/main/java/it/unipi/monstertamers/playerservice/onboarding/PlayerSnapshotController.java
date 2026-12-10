package it.unipi.monstertamers.playerservice.onboarding;

import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PlayerSnapshotController {
    private final PlayerSnapshots snapshots;

    public PlayerSnapshotController(PlayerSnapshots snapshots) {
        this.snapshots = snapshots;
    }

    @PostMapping("/internal/v1/player-snapshots")
    public ResponseEntity<PlayerSnapshots.Snapshot> snapshot(@AuthenticationPrincipal Jwt jwt,
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @RequestBody PlayerSnapshots.Request request) {
        if (request.playerId() == null) {
            throw new OnboardingException(400, "INVALID_REQUEST", false);
        }
        UUID caller;
        try {
            caller = UUID.fromString(jwt.getClaimAsString("player_id"));
        } catch (IllegalArgumentException | NullPointerException error) {
            throw new OnboardingException(403, "FORBIDDEN", false);
        }
        if (!request.playerId().equals(caller)) {
            throw new OnboardingException(403, "FORBIDDEN", false);
        }
        var result = snapshots.freeze(request, key);
        return ResponseEntity.status(result.created() ? 201 : 200).body(result.snapshot());
    }
}
