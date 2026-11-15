package it.unipi.monstertamers.playerservice.onboarding;

import java.net.URI;
import java.nio.file.Path;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("player.onboarding")
public record OnboardingSettings(String internalAudience, String webClientId, String collectionClientId,
        String collectionSubject, URI collectionOrigin, Path collectionTokenFile, Path collectionCertificate) { }
