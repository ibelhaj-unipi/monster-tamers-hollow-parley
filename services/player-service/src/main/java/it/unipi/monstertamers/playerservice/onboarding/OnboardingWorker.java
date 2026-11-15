package it.unipi.monstertamers.playerservice.onboarding;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
@ConditionalOnProperty(name="player.onboarding.worker-enabled",havingValue="true",matchIfMissing=true)
public class OnboardingWorker {
    private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger(OnboardingWorker.class);
    private final OnboardingService service;
    public OnboardingWorker(OnboardingService service){this.service=service;}
    @Scheduled(fixedDelayString="${player.onboarding.retry-delay-ms:2000}",initialDelayString="${player.onboarding.retry-delay-ms:2000}")
    public void retry() {
        try { service.retryOne(); }
        catch(OnboardingException error) { LOG.warn("Onboarding retry deferred: {}",error.code()); }
    }
}
