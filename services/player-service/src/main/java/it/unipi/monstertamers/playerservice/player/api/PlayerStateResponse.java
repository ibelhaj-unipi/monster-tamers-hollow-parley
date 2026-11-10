package it.unipi.monstertamers.playerservice.player.api;

import java.math.BigInteger;
import java.util.UUID;
import it.unipi.monstertamers.playerservice.player.domain.Charter;

public record PlayerStateResponse(UUID playerId, Charter charter, String standing, int rank) {
    public static int rankFor(BigInteger standing) {
        if (standing.signum() < 0) throw new IllegalArgumentException("Standing cannot be negative");
        return standing.compareTo(BigInteger.valueOf(120)) >= 0 ? 3
            : standing.compareTo(BigInteger.valueOf(30)) >= 0 ? 2 : 1;
    }
}
