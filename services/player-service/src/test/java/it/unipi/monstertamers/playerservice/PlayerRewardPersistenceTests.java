package it.unipi.monstertamers.playerservice;

import static org.assertj.core.api.Assertions.*;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import it.unipi.monstertamers.playerservice.onboarding.Onboarding;
import it.unipi.monstertamers.playerservice.onboarding.OnboardingException;
import it.unipi.monstertamers.playerservice.onboarding.OnboardingRepository;
import it.unipi.monstertamers.playerservice.onboarding.PlayerSnapshots;
import it.unipi.monstertamers.playerservice.player.domain.Charter;
import it.unipi.monstertamers.playerservice.player.persistence.PlayerRepository;
import it.unipi.monstertamers.playerservice.player.persistence.PlayerStateRepository;
import it.unipi.monstertamers.playerservice.reward.*;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties="player.onboarding.worker-enabled=false")
@Testcontainers
class PlayerRewardPersistenceTests {
    @Container static final PostgreSQLContainer DB = new PostgreSQLContainer("postgres:16-alpine")
            .withDatabaseName("player_db").withUsername("postgres").withPassword("test-admin")
            .withInitScript("db/init-player-roles.sql");
    @Autowired PlayerRepository players;
    @Autowired PlayerStateRepository states;
    @Autowired StandingReceiptRepository receipts;
    @Autowired JdbcTemplate jdbc;
    @Autowired OnboardingRepository onboarding;
    @Autowired PlayerSnapshots snapshots;

    @DynamicPropertySource static void configuration(DynamicPropertyRegistry r) {
        r.add("PLAYER_OIDC_ISSUER", () -> "https://issuer.example");
        r.add("PLAYER_OIDC_JWK_SET_URI", () -> "https://issuer.example/jwks");
        r.add("PLAYER_OIDC_AUDIENCE", () -> "player");
        r.add("spring.datasource.url", DB::getJdbcUrl);
        r.add("spring.datasource.username", () -> "player_runtime");
        r.add("spring.datasource.password", () -> "runtime-test-password");
        r.add("spring.flyway.enabled", () -> "true");
        r.add("spring.flyway.url", DB::getJdbcUrl);
        r.add("spring.flyway.user", () -> "player_migrator");
        r.add("spring.flyway.password", () -> "migration-test-password");
        r.add("spring.flyway.default-schema", () -> "player_service");
        r.add("spring.flyway.schemas", () -> "player_service");
        r.add("spring.flyway.placeholders.runtime-role", () -> "player_runtime");
    }
    private UUID player() {
        UUID id = players.createOrGet("https://reward.example", UUID.randomUUID().toString(), null).playerId();
        states.initialize(id); return id;
    }
    private static StandingCommand command(UUID player, int sequence, String outcome, int tier) {
        return new StandingCommand(player, UUID.randomUUID(), Integer.toString(sequence), "a".repeat(64),
                "v1", "b".repeat(64), outcome, tier, UUID.randomUUID(), UUID.randomUUID(), "c".repeat(64));
    }
    @Test void encounterSnapshotRequiresReadinessAndReplaysFrozenState() {
        UUID player = player();
        UUID encounter = UUID.randomUUID();
        String key = "player-snapshot:" + encounter;
        var request = new PlayerSnapshots.Request(encounter, player, 1, Onboarding.RULES);
        assertThatThrownBy(() -> snapshots.freeze(request, key))
                .isInstanceOfSatisfying(OnboardingException.class, error -> assertThat(error.status()).isEqualTo(422));

        completeOnboarding(player);

        var lockedTier = new PlayerSnapshots.Request(UUID.randomUUID(), player, 2, Onboarding.RULES);
        assertThatThrownBy(() -> snapshots.freeze(lockedTier, "locked-tier"))
                .isInstanceOfSatisfying(OnboardingException.class, error -> assertThat(error.status()).isEqualTo(422));
        var first = snapshots.freeze(request, key);
        assertThat(first.created()).isTrue();
        assertThat(first.snapshot().standing()).isEqualTo("0");
        assertThat(first.snapshot().charter()).isEqualTo(Charter.DROVER);
        receipts.settle(command(player, 1, "ACCORD", 1), 0, UUID.randomUUID());

        var replay = snapshots.freeze(request, key);
        assertThat(replay.created()).isFalse();
        assertThat(replay.snapshot()).isEqualTo(first.snapshot());
        assertThatThrownBy(() -> snapshots.freeze(new PlayerSnapshots.Request(
                UUID.randomUUID(), player, 1, Onboarding.RULES), key))
                .isInstanceOfSatisfying(OnboardingException.class, error -> assertThat(error.status()).isEqualTo(409));
        var fresh = snapshots.freeze(new PlayerSnapshots.Request(UUID.randomUUID(), player, 1, Onboarding.RULES),
                "after-standing");
        assertThat(fresh.snapshot().standing()).isEqualTo("10");
        assertThat(fresh.snapshot().playerAppliedResultSeq()).isEqualTo("1");
    }

    @Test void concurrentSnapshotRetriesCreateExactlyOneSnapshot() throws Exception {
        UUID player = player();
        completeOnboarding(player);
        UUID encounter = UUID.randomUUID();
        var request = new PlayerSnapshots.Request(encounter, player, 1, Onboarding.RULES);
        var ready = new CountDownLatch(1);
        try (var threads = Executors.newFixedThreadPool(4)) {
            var results = new ArrayList<Future<PlayerSnapshots.Result>>();
            for (int i = 0; i < 4; i++) {
                results.add(threads.submit(() -> {
                    ready.await();
                    return snapshots.freeze(request, "player-snapshot:" + encounter);
                }));
            }
            ready.countDown();
            var replies = new ArrayList<PlayerSnapshots.Result>();
            for (var result : results) {
                replies.add(result.get(15, java.util.concurrent.TimeUnit.SECONDS));
            }
            assertThat(replies).filteredOn(PlayerSnapshots.Result::created).hasSize(1);
            assertThat(replies).extracting(PlayerSnapshots.Result::snapshot).containsOnly(replies.getFirst().snapshot());
        }
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM player_service.encounter_snapshots WHERE encounter_id = ?",
                Integer.class, encounter)).isEqualTo(1);
    }

    private void completeOnboarding(UUID player) {
        states.selectCharter(player, Charter.DROVER);
        onboarding.start(player, "starter-snapshot-test", Onboarding.RULES);
        UUID grant = onboarding.source(player).grantId();
        var intent = new Onboarding.Intent(player, grant, Onboarding.RULES, Onboarding.POLICY);
        onboarding.complete(intent, new Onboarding.Receipt(UUID.randomUUID(), player, grant, Onboarding.RULES,
                Onboarding.POLICY, List.of(new Onboarding.Starter("Mossgrum", 1),
                new Onboarding.Starter("Quillwick", 1), new Onboarding.Starter("Glimmoth", 1)),
                UUID.randomUUID().toString(), java.time.Instant.now()));
    }

    @Test void everyOutcomeTierAndBonusUsesApprovedFormula() {
        for (String outcome : List.of("FLAWLESS_ACCORD", "ACCORD", "TRUCE", "REBUFF")) {
            for (int tier = 1; tier <= 3; tier++) {
                int multiplier = switch (outcome) { case "FLAWLESS_ACCORD" -> 15; case "ACCORD" -> 10; case "TRUCE" -> 3; default -> 0; };
                for (int bonus : outcome.equals("TRUCE") || outcome.equals("REBUFF") ? List.of(0) : List.of(0,5)) {
                    UUID player = player(); var c = command(player, 1, outcome, tier);
                    var receipt = receipts.settle(c, bonus, UUID.randomUUID()).receipt();
                    assertThat(receipt.baseStanding()).isEqualTo(Integer.toString(multiplier * tier));
                    assertThat(receipt.bonusStanding()).isEqualTo(Integer.toString(bonus));
                    assertThat(receipt.standingAfter()).isEqualTo(Integer.toString(multiplier * tier + bonus));
                    assertThat(states.find(player).orElseThrow().standing()).isEqualTo(receipt.standingAfter());
                }
            }
        }
    }
    @Test void replaySurvivesFreshRepositoryAndMissingSequenceDoesNotMutate() {
        UUID player = player(); var c = command(player,1,"ACCORD",1); UUID entitlement = UUID.randomUUID();
        var first = receipts.settle(c,0,entitlement);
        var reopened = new StandingReceiptRepository(jdbc);
        assertThat(reopened.settle(c,0,entitlement).created()).isFalse();
        assertThat(reopened.find(c.encounterId()).orElseThrow().receipt()).isEqualTo(first.receipt());
        assertThatThrownBy(() -> receipts.settle(command(player,3,"ACCORD",1),0,UUID.randomUUID()))
                .isInstanceOfSatisfying(RewardException.class, e -> { assertThat(e.code()).isEqualTo("SEQUENCE_GAP"); assertThat(e.retryable()).isTrue(); });
        assertThat(states.find(player).orElseThrow().standing()).isEqualTo("10");
        assertThat(jdbc.queryForObject("SELECT applied_result_seq::text FROM player_service.player_state WHERE player_id=?",String.class,player)).isEqualTo("1");
    }
    @Test void conflictingPayloadAndReusedEntitlementRollbackCompletely() {
        UUID player = player(); var c = command(player,1,"ACCORD",1); UUID entitlement=UUID.randomUUID();
        receipts.settle(c,0,entitlement);
        var changed = new StandingCommand(player,c.encounterId(),"1",c.resultDigest(),c.rulesVersion(),c.policyDigest(),"FLAWLESS_ACCORD",1,c.speciesId(),c.collectionReceiptId(),c.collectionReceiptDigest());
        assertThatThrownBy(() -> receipts.settle(changed,0,entitlement)).isInstanceOf(RewardException.class);
        var second = command(player,2,"ACCORD",1);
        assertThatThrownBy(() -> receipts.settle(second,5,entitlement)).isInstanceOf(RewardException.class);
        assertThat(receipts.find(second.encounterId())).isEmpty();
        assertThat(states.find(player).orElseThrow().standing()).isEqualTo("10");
        assertThat(jdbc.queryForObject("SELECT applied_result_seq::text FROM player_service.player_state WHERE player_id=?",String.class,player)).isEqualTo("1");
    }
    @Test void concurrentDuplicateRequestsCommitOneReceiptAndOrderedDistinctRewardsDoNotLoseUpdates() throws Exception {
        UUID player = player(); var c=command(player,1,"ACCORD",1); UUID entitlement=UUID.randomUUID();
        try (var threads=Executors.newFixedThreadPool(8)) {
            var latch=new CountDownLatch(1); var work=new ArrayList<Future<StandingReceiptRepository.SettlementResult>>();
            for(int i=0;i<8;i++) work.add(threads.submit(() -> { latch.await();return receipts.settle(c,0,entitlement); }));
            latch.countDown(); int created=0; var ids=new java.util.HashSet<UUID>();
            for(var f:work) { var r=f.get();if(r.created())created++;ids.add(r.receipt().receiptId()); }
            assertThat(created).isEqualTo(1);assertThat(ids).hasSize(1);
            var second=command(player,2,"ACCORD",1);var third=command(player,3,"ACCORD",1);
            var secondId=UUID.randomUUID();var thirdId=UUID.randomUUID();
            var a=threads.submit(() -> receipts.settle(second,0,secondId));
            var b=threads.submit(() -> { try { return receipts.settle(third,5,thirdId); } catch(RewardException e) { if(!e.code().equals("SEQUENCE_GAP"))throw e;return null; } });
            a.get();if(b.get()==null)receipts.settle(third,5,thirdId);
        }
        assertThat(states.find(player).orElseThrow().standing()).isEqualTo("35");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM player_service.standing_receipts WHERE player_id=?",Integer.class,player)).isEqualTo(3);
    }
    @Test void runtimeCannotRewriteStateOrLedgerAndZeroRewardsAdvanceSequence() {
        UUID player=player();var c=command(player,1,"REBUFF",3);receipts.settle(c,0,UUID.randomUUID());
        assertThat(states.find(player).orElseThrow().standing()).isEqualTo("0");
        for(String sql:List.of("UPDATE player_service.player_state SET standing=500", "DELETE FROM player_service.standing_receipts", "UPDATE player_service.standing_receipts SET request_digest='bad'", "INSERT INTO player_service.standing_receipts DEFAULT VALUES", "ALTER TABLE player_service.standing_receipts ADD COLUMN unauthorized TEXT"))
            assertThatThrownBy(() -> jdbc.execute(sql)).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> receipts.settle(command(player,2,"REBUFF",3),5,UUID.randomUUID())).isInstanceOf(RewardException.class);
        assertThat(jdbc.queryForObject("SELECT applied_result_seq::text FROM player_service.player_state WHERE player_id=?",String.class,player)).isEqualTo("1");
    }
    @Test void exactStandingRankAndCanonicalStringsAreRetained() throws Exception {
        UUID player=player();
        try(Connection c=DriverManager.getConnection(DB.getJdbcUrl(),"player_migrator","migration-test-password");var q=c.prepareStatement("UPDATE player_service.player_state SET standing=120.00 WHERE player_id=?")) { q.setObject(1,player);q.executeUpdate(); }
        var result=receipts.settle(command(player,1,"TRUCE",1),0,UUID.randomUUID()).receipt();
        assertThat(result.standingBefore()).isEqualTo("120");assertThat(result.standingAfter()).isEqualTo("123");assertThat(result.rankAfter()).isEqualTo(3);
    }
    @Test void sqlRankChangesAtExactRewardThresholds() throws Exception {
        for (int[] fixture : List.of(new int[]{27,30,2}, new int[]{117,120,3}, new int[]{29,29,1}, new int[]{119,119,2})) {
            UUID player=player();
            try(Connection c=DriverManager.getConnection(DB.getJdbcUrl(),"player_migrator","migration-test-password");var q=c.prepareStatement("UPDATE player_service.player_state SET standing=? WHERE player_id=?")) {
                q.setInt(1,fixture[0]);q.setObject(2,player);q.executeUpdate();
            }
            var result=receipts.settle(command(player,1,fixture[0]==27||fixture[0]==117?"TRUCE":"REBUFF",1),0,UUID.randomUUID()).receipt();
            assertThat(result.standingAfter()).isEqualTo(Integer.toString(fixture[1]));assertThat(result.rankAfter()).isEqualTo(fixture[2]);
        }
    }

}
