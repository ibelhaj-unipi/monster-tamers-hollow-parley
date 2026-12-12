package it.unipi.monstertamers.playerservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import it.unipi.monstertamers.playerservice.onboarding.OnboardingException;
import it.unipi.monstertamers.playerservice.onboarding.PlayerSnapshotController;
import it.unipi.monstertamers.playerservice.onboarding.PlayerSnapshots;
import it.unipi.monstertamers.playerservice.reward.RewardAuthorization;
import it.unipi.monstertamers.playerservice.reward.RewardSettings;

class PlayerSnapshotAuthorizationTests {
    private static final UUID PLAYER = UUID.randomUUID();

    @Test void snapshotRequiresHttpsInternalAudienceEncounterIdentityAndDedicatedScope() {
        var settings = new RewardSettings("v1.0", "policy", "player-internal",
                "encounter-service", "encounter-account", null, null, null);
        var authorization = new RewardAuthorization(settings, "player");
        var request = new MockHttpServletRequest("POST", "/internal/v1/player-snapshots");
        request.setSecure(true);
        var trusted = token("encounter-account", List.of("player", "player-internal"), "player:snapshot:write");
        assertThat(authorization.snapshot(new JwtAuthenticationToken(trusted), request)).isTrue();
        assertThat(authorization.snapshot(new JwtAuthenticationToken(
                token("encounter-account", List.of("player"), "player:snapshot:write")), request)).isFalse();
        assertThat(authorization.snapshot(new JwtAuthenticationToken(
                token("encounter-account", List.of("player", "player-internal"), "player:standing:write")), request)).isFalse();
        assertThat(authorization.snapshot(new JwtAuthenticationToken(
                token("other-account", List.of("player", "player-internal"), "player:snapshot:write")), request)).isFalse();
        request.setSecure(false);
        assertThat(authorization.snapshot(new JwtAuthenticationToken(trusted), request)).isFalse();
    }

    @Test void mismatchedSignedPlayerCannotFreezeAnEncounterSnapshot() {
        var snapshots = mock(PlayerSnapshots.class);
        var controller = new PlayerSnapshotController(snapshots);
        var caller = token("encounter-account", List.of("player", "player-internal"), "player:snapshot:write");
        var request = new PlayerSnapshots.Request(UUID.randomUUID(), UUID.randomUUID(), 1, "v1.0");
        assertThatThrownBy(() -> controller.snapshot(caller, "request-key", request))
                .isInstanceOfSatisfying(OnboardingException.class, error -> assertThat(error.status()).isEqualTo(403));
        verifyNoInteractions(snapshots);
    }

    private static Jwt token(String subject, List<String> audiences, String scope) {
        return Jwt.withTokenValue("fixture").header("alg", "RS256").subject(subject).audience(audiences)
                .claim("azp", "encounter-service").claim("scope", scope).claim("player_id", PLAYER.toString()).build();
    }
}
