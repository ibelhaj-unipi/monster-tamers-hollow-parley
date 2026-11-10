package it.unipi.monstertamers.playerservice;

import java.math.BigInteger;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import it.unipi.monstertamers.playerservice.player.api.PlayerStateResponse;

class PlayerRankTests {
    @Test void exactBoundariesAndLargeStanding() {
        String[] values = {"0", "29", "30", "119", "120", "121", "999999999999999999999999999999999999999"};
        int[] expected = {1, 1, 2, 2, 3, 3, 3};
        for (int i = 0; i < values.length; i++) assertThat(PlayerStateResponse.rankFor(new BigInteger(values[i]))).isEqualTo(expected[i]);
        assertThatThrownBy(() -> PlayerStateResponse.rankFor(BigInteger.valueOf(-1))).isInstanceOf(IllegalArgumentException.class);
    }
}
