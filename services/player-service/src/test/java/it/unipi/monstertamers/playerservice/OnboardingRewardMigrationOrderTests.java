package it.unipi.monstertamers.playerservice;

import static org.assertj.core.api.Assertions.*;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.flywaydb.core.Flyway;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import it.unipi.monstertamers.playerservice.onboarding.*;

class OnboardingRewardMigrationOrderTests {
    @Test void rewardV3AfterOnboardingPreservesCompletedReceipt() {
        try(var db=new PostgreSQLContainer("postgres:16-alpine").withDatabaseName("player_db").withUsername("postgres")
                .withPassword("admin-test").withInitScript("db/init-player-roles.sql")) {
            db.start();
            var main=Flyway.configure().dataSource(db.getJdbcUrl(),"player_migrator","migration-test-password")
                    .locations("classpath:db/migration").defaultSchema("player_service").schemas("player_service")
                    .placeholders(Map.of("runtime-role","player_runtime")).target("2").load();
            OnboardingMigrations.migrate(main);
            var runtime=new JdbcTemplate(new DriverManagerDataSource(db.getJdbcUrl(),"player_runtime","runtime-test-password"));
            UUID p=UUID.randomUUID();runtime.update("INSERT INTO player_service.players(player_id,oidc_issuer,oidc_subject) VALUES(?,'https://issuer.example',?)",p,p.toString());
            runtime.update("INSERT INTO player_service.player_state(player_id) VALUES(?)",p);
            runtime.update("UPDATE player_service.player_state SET charter='MEDIATOR' WHERE player_id=?",p);
            var repository=new OnboardingRepository(runtime);var ack=repository.start(p,"key",Onboarding.RULES);var s=repository.source(p);
            var intent=new Onboarding.Intent(p,s.grantId(),s.rulesVersion(),s.starterPolicyDigest());
            repository.complete(intent,PlayerOnboardingPersistenceTests.receipt(intent));
            var upgraded=Flyway.configure().configuration(main.getConfiguration()).target("latest").load();
            OnboardingMigrations.migrate(upgraded);
            assertThat(upgraded.info().current().getVersion().getVersion()).isEqualTo("3");
            assertThat(repository.start(p,"new-key",Onboarding.RULES)).isEqualTo(ack);
            assertThat(runtime.queryForObject("SELECT count(*) FROM player_service.starter_onboarding WHERE player_id=? AND receipt IS NOT NULL",Integer.class,p)).isEqualTo(1);
            assertThat(runtime.queryForObject("SELECT applied_result_seq::text FROM player_service.player_state WHERE player_id=?",String.class,p)).isEqualTo("0");
        }
    }
}
