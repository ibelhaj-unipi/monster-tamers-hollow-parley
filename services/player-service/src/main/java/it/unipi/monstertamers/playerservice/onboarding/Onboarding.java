package it.unipi.monstertamers.playerservice.onboarding;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class Onboarding {
    public static final String RULES = "v1.0";
    public static final String POLICY = "74b5c2155886f520e9dd24b5ae1dba9681386d521d46425f961a0ebfc5d7c586";
    private Onboarding() { }
    public record Intent(UUID playerId, UUID grantId, String rulesVersion, String starterPolicyDigest) { }
    public record Ack(UUID onboardingId, String status) { }
    public record Starter(String species, int initialBond) { }
    public record Receipt(UUID receiptId, UUID playerId, UUID grantId, String rulesVersion,
            String starterPolicyDigest, List<Starter> starters, String collectionVersion, Instant committedAt) {
        public Receipt { starters = starters == null ? List.of() : List.copyOf(starters); }
    }
    public record Source(UUID playerId, UUID grantId, String rulesVersion, String starterPolicyDigest,
            boolean charterSelected, boolean requested) { }
    public static void verify(Intent intent, Receipt receipt) {
        if (receipt == null || receipt.receiptId() == null || !intent.playerId().equals(receipt.playerId())
                || !intent.grantId().equals(receipt.grantId()) || !intent.rulesVersion().equals(receipt.rulesVersion())
                || !intent.starterPolicyDigest().equals(receipt.starterPolicyDigest())
                || receipt.committedAt() == null || receipt.collectionVersion() == null
                || receipt.collectionVersion().isBlank() || receipt.collectionVersion().length() > 256
                || receipt.starters().size() != 3
                || receipt.starters().stream().anyMatch(s -> s.species() == null || s.initialBond() != 1)
                || !receipt.starters().stream().map(Starter::species).collect(java.util.stream.Collectors.toSet())
                    .equals(Set.of("Mossgrum", "Quillwick", "Glimmoth")))
            throw new OnboardingException(409, "KEY_CONFLICT", false);
    }
}
