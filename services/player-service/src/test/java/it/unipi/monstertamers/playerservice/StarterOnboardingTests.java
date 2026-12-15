package it.unipi.monstertamers.playerservice;

import static org.assertj.core.api.Assertions.*;
import it.unipi.monstertamers.playerservice.onboarding.StarterOnboarding;
import it.unipi.monstertamers.playerservice.onboarding.StarterOnboarding.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class StarterOnboardingTests {
    static final Policy POLICY = new Policy("v1.0", "a".repeat(64));
    static final UUID PLAYER = UUID.randomUUID();
    static Receipt receipt(Request r) {
        return new Receipt(UUID.randomUUID(), r.playerId(), r.grantId(), r.policy(),
                List.of(new Entry(Species.MOSSGRUM,1),new Entry(Species.QUILLWICK,1),new Entry(Species.GLIMMOTH,1)),
                "collection-v1", Instant.parse("2026-11-10T00:00:00Z"));
    }
    /** Contract fake only: production persistence and its SQL/concurrency tests remain required. */
    static final class MemoryStore implements Store {
        final Map<UUID,State> states = new HashMap<>();
        final Map<String,String> keys = new HashMap<>();
        final Set<UUID> eligible = new HashSet<>(Set.of(PLAYER));
        boolean failCompletion;
        @Override public synchronized Ack start(UUID player, String key, String rules, Policy current) {
            String scoped = player + ":" + key;
            if (keys.containsKey(scoped)) {
                if (!keys.get(scoped).equals(rules)) throw new Conflict();
                return new Ack(states.get(player).request().grantId(), Status.PENDING);
            }
            State existing = states.get(player);
            if (existing != null) {
                if (!existing.request().policy().rulesVersion().equals(rules)) throw new Conflict();
            } else {
                if (!eligible.contains(player)) throw new Conflict();
                if (!current.rulesVersion().equals(rules)) throw new Conflict();
                states.put(player, new State(new Request(player,UUID.randomUUID(),current),null));
            }
            keys.put(scoped,rules);
            return new Ack(states.get(player).request().grantId(),Status.PENDING);
        }
        @Override public synchronized State load(UUID player) {
            State s=states.get(player); if(s==null) throw new Conflict(); return s;
        }
        @Override public synchronized void complete(Request expected, Receipt receipt) {
            if(failCompletion) { failCompletion=false; throw new Unavailable(); }
            State old=load(expected.playerId());
            if(!old.request().equals(expected) || (old.receipt()!=null && !old.receipt().equals(receipt))) throw new Conflict();
            if(states.values().stream().anyMatch(s -> s.receipt()!=null
                    && s.receipt().receiptId().equals(receipt.receiptId()) && !s.request().equals(expected))) throw new Conflict();
            states.put(expected.playerId(),new State(expected,receipt));
        }
    }
    static final class MockCollection implements StarterOnboarding.Collection {
        final Map<UUID,Receipt> receipts = new HashMap<>();
        final AtomicInteger effects = new AtomicInteger();
        boolean fail;
        @Override public synchronized Receipt grantAndRead(Request r) {
            if(fail) throw new Unavailable();
            return receipts.computeIfAbsent(r.playerId(), p -> {effects.incrementAndGet();return receipt(r);});
        }
    }
    final MemoryStore store = new MemoryStore();
    final MockCollection collection = new MockCollection();
    final StarterOnboarding service = new StarterOnboarding(store,collection,POLICY);

    @Test void provisioningDoesNotGrantAndStartingOnlyPersistsPending() {
        assertThat(collection.effects).hasValue(0);
        Ack ack=service.start(PLAYER,"key","v1.0");
        assertThat(ack.status()).isEqualTo(Status.PENDING);
        assertThat(store.load(PLAYER).receipt()).isNull();
        assertThat(collection.effects).hasValue(0);
    }
    @Test void allKeysAndRestartsReuseOneGrantAndOriginalAcknowledgement() {
        Ack first=service.start(PLAYER,"key","v1.0");
        assertThat(service.start(PLAYER,"other","v1.0")).isEqualTo(first);
        assertThat(service.retry(PLAYER)).isEqualTo(Status.READY);
        var restarted=new StarterOnboarding(store,collection,new Policy("v2","b".repeat(64)));
        store.eligible.clear(); // Replay precedes mutable prerequisites/policy.
        assertThat(restarted.start(PLAYER,"key","v1.0")).isEqualTo(first);
        assertThat(restarted.start(PLAYER,"fresh","v1.0")).isEqualTo(first);
        assertThat(restarted.retry(PLAYER)).isEqualTo(Status.READY);
        assertThat(collection.effects).hasValue(1);
    }
    @Test void outageStaysPendingAndRetryUsesPersistedPolicyAfterRedeploy() {
        service.start(PLAYER,"key","v1.0");collection.fail=true;
        assertThatThrownBy(() -> service.retry(PLAYER)).isInstanceOf(Unavailable.class);
        assertThat(store.load(PLAYER).status()).isEqualTo(Status.PENDING);
        collection.fail=false;
        new StarterOnboarding(store,collection,new Policy("v2","b".repeat(64))).retry(PLAYER);
        assertThat(store.load(PLAYER).receipt().policy()).isEqualTo(POLICY);
    }
    @Test void lostLocalCommitAfterRemoteGrantDoesNotDuplicateEffect() {
        service.start(PLAYER,"key","v1.0");store.failCompletion=true;
        assertThatThrownBy(() -> service.retry(PLAYER)).isInstanceOf(Unavailable.class);
        assertThat(store.load(PLAYER).status()).isEqualTo(Status.PENDING);
        service.retry(PLAYER);
        assertThat(collection.effects).hasValue(1);
    }
    @Test void concurrentStartsAndWorkersUseSameSemanticGrant() throws Exception {
        try(var pool=Executors.newFixedThreadPool(8)) {
            var starts=new ArrayList<Future<Ack>>();
            for(int i=0;i<16;i++){String key="key"+i;starts.add(pool.submit(() -> service.start(PLAYER,key,"v1.0")));}
            var ids=new HashSet<UUID>();for(var f:starts)ids.add(f.get().onboardingId());
            assertThat(ids).hasSize(1);
            var workers=new ArrayList<Future<Status>>();
            for(int i=0;i<16;i++)workers.add(pool.submit(() -> service.retry(PLAYER)));
            for(var f:workers)assertThat(f.get()).isEqualTo(Status.READY);
        }
        assertThat(collection.effects).hasValue(1);
    }
    @Test void changedPayloadUnsupportedRulesAndMissingPrerequisitesFail() {
        assertThatThrownBy(() -> service.start(UUID.randomUUID(),"key","v1.0")).isInstanceOf(Conflict.class);
        assertThatThrownBy(() -> service.start(PLAYER,"key","v2")).isInstanceOf(Conflict.class);
        service.start(PLAYER,"key","v1.0");
        assertThatThrownBy(() -> service.start(PLAYER,"key","v2")).isInstanceOf(Conflict.class);
        assertThatThrownBy(() -> service.start(PLAYER,"new","v2")).isInstanceOf(Conflict.class);
        assertThat(collection.effects).hasValue(0);
    }
    @Test void rejectsMissingWrongPlayerGrantPolicyAndIncompleteReceipts() {
        Request r=new Request(PLAYER,UUID.randomUUID(),POLICY);Receipt good=receipt(r);
        for(Receipt bad:List.of(
                new Receipt(null,PLAYER,r.grantId(),POLICY,good.entries(),"v",good.committedAt()),
                new Receipt(good.receiptId(),UUID.randomUUID(),r.grantId(),POLICY,good.entries(),"v",good.committedAt()),
                new Receipt(good.receiptId(),PLAYER,UUID.randomUUID(),POLICY,good.entries(),"v",good.committedAt()),
                new Receipt(good.receiptId(),PLAYER,r.grantId(),new Policy("v2","b".repeat(64)),good.entries(),"v",good.committedAt()),
                new Receipt(good.receiptId(),PLAYER,r.grantId(),POLICY,good.entries().subList(0,2),"v",good.committedAt()),
                new Receipt(good.receiptId(),PLAYER,r.grantId(),POLICY,good.entries(),"",good.committedAt()),
                new Receipt(good.receiptId(),PLAYER,r.grantId(),POLICY,good.entries(),"v",null)))
            assertThatThrownBy(() -> StarterOnboarding.verify(r,bad)).isInstanceOf(Conflict.class);
        assertThatThrownBy(() -> StarterOnboarding.verify(r,null)).isInstanceOf(Conflict.class);
        StarterOnboarding.verify(r,good);
    }
    @Test void rejectsDuplicateSpeciesAndWrongInitialBondsAndLeavesPending() {
        service.start(PLAYER,"key","v1.0");
        for(List<Entry> entries:List.of(
                List.of(new Entry(Species.MOSSGRUM,1),new Entry(Species.MOSSGRUM,1),new Entry(Species.GLIMMOTH,1)),
                List.of(new Entry(Species.MOSSGRUM,5),new Entry(Species.QUILLWICK,1),new Entry(Species.GLIMMOTH,1)))) {
            var badService=new StarterOnboarding(store,r -> new Receipt(UUID.randomUUID(),PLAYER,r.grantId(),POLICY,entries,"v",Instant.now()),POLICY);
            assertThatThrownBy(() -> badService.retry(PLAYER)).isInstanceOf(Conflict.class);
            assertThat(store.load(PLAYER).status()).isEqualTo(Status.PENDING);
        }
    }
    @Test void receiptEntriesAreImmutableAndCompletionCannotReplaceReceipt() {
        Request r=new Request(PLAYER,UUID.randomUUID(),POLICY);var list=new ArrayList<>(receipt(r).entries());
        Receipt immutable=new Receipt(UUID.randomUUID(),PLAYER,r.grantId(),POLICY,list,"v",Instant.now());
        list.clear();assertThat(immutable.entries()).hasSize(3);
        assertThatThrownBy(() -> immutable.entries().clear()).isInstanceOf(UnsupportedOperationException.class);
        service.start(PLAYER,"key","v1.0");service.retry(PLAYER);
        assertThatThrownBy(() -> store.complete(store.load(PLAYER).request(),receipt(store.load(PLAYER).request()))).isInstanceOf(Conflict.class);
    }
    @Test void malformedInputsAndPolicyFailBeforeStoreAccess() {
        for(String key:List.of("","bad\nkey","x".repeat(129)))
            assertThatThrownBy(() -> service.start(PLAYER,key,"v1.0")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Policy("v1","not-a-digest")).isInstanceOf(IllegalArgumentException.class);
        assertThat(store.states).isEmpty();
    }
}
