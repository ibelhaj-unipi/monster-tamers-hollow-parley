package it.unipi.monstertamers.playerservice.reward;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import tools.jackson.databind.json.JsonMapper;

public final class RewardDigests {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private RewardDigests() { }

    public static String command(StandingCommand c) {
        return digest(c.playerId(), c.encounterId(), c.resultSeq(), c.resultDigest(), c.rulesVersion(),
                c.policyDigest(), c.outcome(), c.tier(), c.speciesId(), c.collectionReceiptId(), c.collectionReceiptDigest());
    }
    public static String collectionReceipt(CollectionReceipt r) {
        var b = r.bonusEntitlement();
        return digest(r.receiptId(), r.playerId(), r.encounterId(), r.resultSeq(), r.resultDigest(),
                r.rulesVersion(), r.policyDigest(), r.outcome(), r.tier(), r.speciesId(), r.decision(),
                r.bondBefore(), r.bondAfter(), b.entitlementId(), b.kind(), b.standingAmount(),
                r.collectionVersion(), java.time.Instant.parse(r.committedAt()).toString());
    }
    private static String digest(Object... values) {
        var strings = Arrays.stream(values).map(v -> v == null ? null : v.toString()).toList();
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(JSON.writeValueAsString(strings).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
    }
}
