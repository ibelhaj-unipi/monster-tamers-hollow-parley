package it.unipi.monstertamers.playerservice.reward;

import java.net.URI;
import java.nio.file.Path;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("player.rewards")
public record RewardSettings(String rulesVersion, String policyDigest, String internalAudience,
        String encounterClientId, String encounterSubject, URI collectionOrigin, Path collectionTokenFile,
        Path collectionCertificate) { }
