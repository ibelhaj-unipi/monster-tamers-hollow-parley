package it.unipi.monstertamers.playerservice.onboarding;

import org.flywaydb.core.Flyway;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OnboardingMigrations {
    @Bean
    FlywayMigrationStrategy playerMigrationStrategy() { return OnboardingMigrations::migrate; }
    public static void migrate(Flyway player) {
        player.migrate();
        Flyway.configure().configuration(player.getConfiguration())
                .locations("classpath:db/onboarding").table("onboarding_schema_history")
                .baselineOnMigrate(true).baselineVersion("0").target("latest")
                .load().migrate();
    }
}
