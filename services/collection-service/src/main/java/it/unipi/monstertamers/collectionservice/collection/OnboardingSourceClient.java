package it.unipi.monstertamers.collectionservice.collection;

import java.util.UUID;

public interface OnboardingSourceClient {
	OnboardingSource read(UUID playerId);
}
