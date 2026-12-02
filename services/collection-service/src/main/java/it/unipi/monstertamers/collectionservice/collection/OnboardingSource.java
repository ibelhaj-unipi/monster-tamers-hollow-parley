package it.unipi.monstertamers.collectionservice.collection;

import java.util.UUID;

public record OnboardingSource(UUID playerId, UUID grantId, String rulesVersion, String starterPolicyDigest,
		boolean charterSelected, boolean requested) { }
