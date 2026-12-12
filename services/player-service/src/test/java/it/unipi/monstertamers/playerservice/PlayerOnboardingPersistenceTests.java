package it.unipi.monstertamers.playerservice;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import it.unipi.monstertamers.playerservice.onboarding.*;
import it.unipi.monstertamers.playerservice.player.persistence.*;
import it.unipi.monstertamers.playerservice.player.domain.Charter;
import static it.unipi.monstertamers.playerservice.onboarding.Onboarding.*;

@SpringBootTest(properties="player.onboarding.worker-enabled=false")
@Testcontainers
class PlayerOnboardingPersistenceTests {
    @Container static final PostgreSQLContainer DB=new PostgreSQLContainer("postgres:16-alpine")
            .withDatabaseName("player_db").withUsername("postgres").withPassword("admin-test")
            .withInitScript("db/init-player-roles.sql");
    @Autowired OnboardingRepository onboarding;
    @Autowired PlayerRepository players;
    @Autowired PlayerStateRepository states;
    @Autowired JdbcTemplate jdbc;
    JdbcTemplate admin;
    @DynamicPropertySource static void configure(DynamicPropertyRegistry r) {
        r.add("PLAYER_OIDC_ISSUER",()->"https://issuer.example");r.add("PLAYER_OIDC_JWK_SET_URI",()->"https://issuer.example/jwks");
        r.add("PLAYER_OIDC_AUDIENCE",()->"player-test");r.add("spring.datasource.url",DB::getJdbcUrl);
        r.add("spring.datasource.username",()->"player_runtime");r.add("spring.datasource.password",()->"runtime-test-password");
        r.add("spring.flyway.enabled",()->"true");r.add("spring.flyway.url",DB::getJdbcUrl);
        r.add("spring.flyway.user",()->"player_migrator");r.add("spring.flyway.password",()->"migration-test-password");
        r.add("spring.flyway.default-schema",()->"player_service");r.add("spring.flyway.schemas",()->"player_service");
        r.add("spring.flyway.placeholders.runtime-role",()->"player_runtime");
    }
    @BeforeEach void clean() {
        admin=new JdbcTemplate(new DriverManagerDataSource(DB.getJdbcUrl(),"player_migrator","migration-test-password"));
        admin.execute("TRUNCATE player_service.onboarding_requests,player_service.starter_onboarding,player_service.player_state,player_service.players CASCADE");
    }
    UUID player(boolean charter) {
        UUID p=players.createOrGet("https://issuer.example",UUID.randomUUID().toString(),null).playerId();states.initialize(p);
        if(charter)states.selectCharter(p,Charter.MEDIATOR);return p;
    }
    static Receipt receipt(Intent i) {
        return new Receipt(UUID.randomUUID(),i.playerId(),i.grantId(),i.rulesVersion(),i.starterPolicyDigest(),
                List.of(new Starter("Mossgrum",1),new Starter("Quillwick",1),new Starter("Glimmoth",1)),"collection-v1",Instant.parse("2026-11-11T00:00:00Z"));
    }
    Intent intent(UUID p) {var s=onboarding.source(p);return new Intent(p,s.grantId(),s.rulesVersion(),s.starterPolicyDigest());}
    void due() {admin.update("UPDATE player_service.starter_onboarding SET next_attempt_at=clock_timestamp()-interval '1 second',lease_until=NULL");}
    @Test void provisioningHasNoGrantAndRequiresCharterAndExistingPlayer() {
        UUID p=player(false);
        assertThat(states.find(p).orElseThrow().onboardingStatus()).isEqualTo("NOT_STARTED");
        assertThatThrownBy(()->onboarding.start(p,"key",RULES)).isInstanceOfSatisfying(OnboardingException.class,e->assertThat(e.code()).isEqualTo("NOT_READY"));
        assertThatThrownBy(()->onboarding.start(UUID.randomUUID(),"key",RULES)).isInstanceOfSatisfying(OnboardingException.class,e->assertThat(e.status()).isEqualTo(404));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM player_service.starter_onboarding",Integer.class)).isZero();
    }
    @Test void startsAndReplaysSurviveNewRepositoriesAndCompletion() {
        UUID p=player(true);var first=onboarding.start(p,"key",RULES);
        assertThat(onboarding.start(p,"new-key",RULES)).isEqualTo(first);
        assertThat(states.find(p).orElseThrow().onboardingStatus()).isEqualTo("PENDING");
        var i=intent(p);var receipt=receipt(i);onboarding.complete(i,receipt);
        var reopened=new OnboardingRepository(jdbc);
        assertThat(reopened.start(p,"key",RULES)).isEqualTo(first);
        assertThat(reopened.start(p,"third-key",RULES)).isEqualTo(first);
        reopened.complete(i,receipt);
        assertThat(states.find(p).orElseThrow().onboardingStatus()).isEqualTo("READY");
        assertThat(states.find(p).orElseThrow().standing()).isEqualTo("0");
        assertThat(states.find(p).orElseThrow().charter()).isEqualTo(Charter.MEDIATOR);
        assertThat(reopened.claim()).isEmpty();
    }
    @Test void changedPayloadAndUnsupportedVersionDoNotAlterExistingIntent() {
        UUID p=player(true);
        assertThatThrownBy(()->onboarding.start(p,"key","v2")).isInstanceOfSatisfying(OnboardingException.class,e->assertThat(e.code()).isEqualTo("RULESET_MISMATCH"));
        var first=onboarding.start(p,"key",RULES);
        for(String key:List.of("key","other"))assertThatThrownBy(()->onboarding.start(p,key,"v2")).isInstanceOf(OnboardingException.class);
        assertThat(onboarding.start(p,"key",RULES)).isEqualTo(first);
    }
    @Test void concurrentStartsUseOneGrantAndKeysAreScopedByPlayer() throws Exception {
        UUID p=player(true);var grants=new HashSet<UUID>();
        try(var pool=Executors.newFixedThreadPool(8)) {
            var jobs=new ArrayList<Future<Ack>>();
            for(int n=0;n<20;n++){String key="key"+n;jobs.add(pool.submit(()->onboarding.start(p,key,RULES)));}
            for(var job:jobs)grants.add(job.get().onboardingId());
        }
        assertThat(grants).hasSize(1);
        assertThat(onboarding.start(player(true),"key0",RULES).onboardingId()).isNotIn(grants);
    }
    @Test void concurrentClaimsAndCompletionsAreAtomic() throws Exception {
        UUID p=player(true);onboarding.start(p,"key",RULES);var i=intent(p);var r=receipt(i);
        try(var pool=Executors.newFixedThreadPool(8)) {
            var claims=new ArrayList<Future<List<Intent>>>();
            for(int n=0;n<16;n++)claims.add(pool.submit(onboarding::claim));
            int count=0;for(var c:claims)count+=c.get().size();assertThat(count).isEqualTo(1);
            var jobs=new ArrayList<Future<?>>();
            for(int n=0;n<16;n++)jobs.add(pool.submit(()->onboarding.complete(i,r)));
            for(var job:jobs)job.get();
        }
        assertThat(states.find(p).orElseThrow().onboardingStatus()).isEqualTo("READY");
        assertThatThrownBy(()->onboarding.complete(i,receipt(i))).isInstanceOf(OnboardingException.class);
    }
    @Test void failedProviderLeavesDurablePendingAndBackoff() {
        UUID p=player(true);onboarding.start(p,"key",RULES);
        var provider=mock(CollectionStarterClient.class);when(provider.grant(any())).thenThrow(OnboardingException.unavailable());
        var service=new OnboardingService(players,onboarding,provider);assertThat(service.retryOne()).isTrue();
        assertThat(states.find(p).orElseThrow().onboardingStatus()).isEqualTo("PENDING");
        assertThat(service.retryOne()).isFalse();
        assertThat(jdbc.queryForObject("SELECT attempts FROM player_service.starter_onboarding WHERE player_id=?",Integer.class,p)).isEqualTo(1);
        due();doAnswer(a->receipt(a.getArgument(0))).when(provider).grant(any());
        assertThat(new OnboardingService(players,new OnboardingRepository(jdbc),provider).retryOne()).isTrue();
        assertThat(states.find(p).orElseThrow().onboardingStatus()).isEqualTo("READY");
    }
    @Test void expiredLeaseRecoversWithoutChangingGrantOrPolicy() {
        UUID p=player(true);onboarding.start(p,"key",RULES);var first=onboarding.claim();
        assertThat(first).containsExactly(intent(p));assertThat(onboarding.claim()).isEmpty();
        admin.update("UPDATE player_service.starter_onboarding SET lease_until=clock_timestamp()-interval '1 second'");
        assertThat(new OnboardingRepository(jdbc).claim()).isEqualTo(first);
    }
    @Test void lostLocalCompletionAfterRemoteCommitReusesImmutableProviderReceipt() {
        UUID p=player(true);onboarding.start(p,"key",RULES);var i=intent(p);var granted=receipt(i);var effects=new AtomicInteger();
        var provider=mock(CollectionStarterClient.class);var ledger=new ConcurrentHashMap<UUID,Receipt>();
        when(provider.grant(any())).thenAnswer(a->ledger.computeIfAbsent(i.playerId(),id->{effects.incrementAndGet();return granted;}));
        var failedStore=spy(new OnboardingRepository(jdbc));doThrow(OnboardingException.unavailable()).when(failedStore).complete(any(),any());
        new OnboardingService(players,failedStore,provider).retryOne();
        assertThat(states.find(p).orElseThrow().onboardingStatus()).isEqualTo("PENDING");
        due();new OnboardingService(players,new OnboardingRepository(jdbc),provider).retryOne();
        assertThat(effects).hasValue(1);assertThat(states.find(p).orElseThrow().onboardingStatus()).isEqualTo("READY");
    }
    @Test void invalidReceiptAndReusedReceiptIdCannotCompleteAnotherPlayer() {
        UUID a=player(true),b=player(true);onboarding.start(a,"key",RULES);onboarding.start(b,"key",RULES);
        var ia=intent(a);var ib=intent(b);var r=receipt(ia);
        assertThatThrownBy(()->onboarding.complete(ib,r)).isInstanceOf(OnboardingException.class);
        onboarding.complete(ia,r);var rb=receipt(ib);
        var reused=new Receipt(r.receiptId(),b,ib.grantId(),RULES,POLICY,rb.starters(),rb.collectionVersion(),rb.committedAt());
        assertThatThrownBy(()->onboarding.complete(ib,reused)).isInstanceOf(OnboardingException.class);
        assertThat(states.find(b).orElseThrow().onboardingStatus()).isEqualTo("PENDING");
    }
    @Test void runtimeCannotRewriteLedgerOrReadReplayKeysAndFunctionsHaveFixedSearchPaths() {
        for(String sql:List.of("INSERT INTO player_service.starter_onboarding DEFAULT VALUES",
                "UPDATE player_service.starter_onboarding SET receipt='{}'", "DELETE FROM player_service.starter_onboarding",
                "TRUNCATE player_service.starter_onboarding", "SELECT * FROM player_service.onboarding_requests",
                "ALTER TABLE player_service.starter_onboarding ADD COLUMN bad TEXT"))
            assertThatThrownBy(()->jdbc.execute(sql)).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(admin.queryForObject("SELECT count(*) FROM pg_proc WHERE proname IN ('start_onboarding','complete_onboarding','claim_onboarding','defer_onboarding') AND prosecdef AND proconfig @> ARRAY['search_path=pg_catalog, pg_temp']",Integer.class)).isEqualTo(4);
        assertThat(admin.queryForObject("SELECT pg_get_userbyid(relowner) FROM pg_class WHERE relname='starter_onboarding'",String.class)).isEqualTo("player_migrator");
    }
    @Test void separateMigrationLedgerIsRepeatableWithoutChangingRewardV3() {
        var flyway=org.flywaydb.core.Flyway.configure().dataSource(DB.getJdbcUrl(),"player_migrator","migration-test-password")
                .locations("classpath:db/migration").defaultSchema("player_service").schemas("player_service")
                .placeholders(Map.of("runtime-role","player_runtime")).load();
        OnboardingMigrations.migrate(flyway);OnboardingMigrations.migrate(flyway);
        assertThat(admin.queryForObject("SELECT max(version) FROM player_service.flyway_schema_history",String.class)).isEqualTo("3");
        assertThat(admin.queryForList(
                "SELECT version FROM player_service.onboarding_schema_history WHERE type = 'SQL' ORDER BY installed_rank",
                String.class)).containsExactly("1", "2");
        assertThat(admin.queryForObject("""
                SELECT NOT has_table_privilege('player_runtime', 'player_service.encounter_snapshots', 'UPDATE')
                   AND NOT has_table_privilege('player_runtime', 'player_service.encounter_snapshots', 'DELETE')
                """, Boolean.class)).isTrue();
    }
}
