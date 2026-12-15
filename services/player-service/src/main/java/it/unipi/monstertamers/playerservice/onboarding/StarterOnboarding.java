package it.unipi.monstertamers.playerservice.onboarding;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Transport-independent preparation. Deliberately not registered as a production bean. */
public final class StarterOnboarding {
    public enum Species { MOSSGRUM, QUILLWICK, GLIMMOTH }
    public enum Status { PENDING, READY }
    public record Policy(String rulesVersion, String digest) {
        public Policy {
            if (rulesVersion == null || rulesVersion.isBlank() || rulesVersion.length() > 256
                    || digest == null || !digest.matches("[0-9a-f]{64}")) throw new IllegalArgumentException("Invalid policy");
        }
    }
    public record Request(UUID playerId, UUID grantId, Policy policy) {
        public Request { Objects.requireNonNull(playerId); Objects.requireNonNull(grantId); Objects.requireNonNull(policy); }
    }
    public record Entry(Species species, int initialBond) { }
    /** Historical grant entries, never the player's current Bonds. */
    public record Receipt(UUID receiptId, UUID playerId, UUID grantId, Policy policy,
                          List<Entry> entries, String collectionVersion, Instant committedAt) {
        public Receipt { entries = entries == null ? List.of() : List.copyOf(entries); }
    }
    public record Ack(UUID onboardingId, Status status) { }
    public record State(Request request, Receipt receipt) {
        public State { Objects.requireNonNull(request); }
        public Status status() { return receipt == null ? Status.PENDING : Status.READY; }
    }
    public static final class Conflict extends RuntimeException { }
    public static final class Unavailable extends RuntimeException { }

    public interface Store {
        /**
         * One transaction: replay (player,key) before mutable policy/Charter checks;
         * otherwise require existing player + Charter and supported requested rules;
         * insert once per player, persist policy + stable grantId + original PENDING ack.
         * Different keys cannot create another grant. Changed key payload conflicts.
         * Returns the original ack even after READY. No Collection state is created.
         */
        Ack start(UUID authenticatedPlayer, String key, String requestedRulesVersion, Policy currentPolicy);
        State load(UUID playerId);
        /**
         * Atomic compare-and-set against the persisted request; unique receiptId and
         * player/grant identity. Same receipt is a no-op; different receipt conflicts.
         * Runtime cannot rewrite request/receipt or set READY through another path.
         */
        void complete(Request expected, Receipt verifiedReceipt);
    }
    public interface Collection {
        /**
         * Proposed consumer port, not an implemented HTTP endpoint. Requires an
         * authenticated Collection response at a configured HTTPS origin. The provider
         * atomically deduplicates by player forever, including different grant IDs,
         * and returns its immutable original receipt. Timeout/invalid transport throws
         * Unavailable. Never follows a caller-provided URL or fabricates success.
         */
        Receipt grantAndRead(Request request);
    }
    private final Store store;
    private final Collection collection;
    private final Policy policy;

    public StarterOnboarding(Store store, Collection collection, Policy policy) {
        this.store = Objects.requireNonNull(store);
        this.collection = Objects.requireNonNull(collection);
        this.policy = Objects.requireNonNull(policy);
    }
    public Ack start(UUID authenticatedPlayer, String key, String rulesVersion) {
        Objects.requireNonNull(authenticatedPlayer);
        if (key == null || !key.matches("[A-Za-z0-9._:-]{1,128}")
                || rulesVersion == null || rulesVersion.isBlank() || rulesVersion.length() > 256)
            throw new IllegalArgumentException("Invalid request");
        return store.start(authenticatedPlayer, key, rulesVersion, policy);
    }
    /** Run from a durable retry worker; external calls never hold a database lock. */
    public Status retry(UUID playerId) {
        State state = store.load(playerId);
        if (state.status() == Status.READY) return Status.READY;
        Receipt receipt = collection.grantAndRead(state.request());
        verify(state.request(), receipt);
        store.complete(state.request(), receipt);
        return Status.READY;
    }
    public static void verify(Request request, Receipt receipt) {
        if (receipt == null || receipt.receiptId() == null
                || !request.playerId().equals(receipt.playerId())
                || !request.grantId().equals(receipt.grantId())
                || !request.policy().equals(receipt.policy())
                || receipt.collectionVersion() == null || receipt.collectionVersion().isBlank()
                || receipt.collectionVersion().length() > 256 || receipt.committedAt() == null
                || receipt.entries().size() != Species.values().length
                || receipt.entries().stream().anyMatch(e -> e.species() == null || e.initialBond() != 1)
                || !receipt.entries().stream().map(Entry::species).collect(java.util.stream.Collectors.toSet())
                    .equals(Set.of(Species.values()))) throw new Conflict();
    }
}
