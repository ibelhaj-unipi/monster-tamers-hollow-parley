package it.unipi.monstertamers.encounterservice.service;

import java.util.List;
import java.util.random.RandomGenerator;

import org.springframework.stereotype.Component;

import it.unipi.monstertamers.encounterservice.rules.Rarity;
import it.unipi.monstertamers.encounterservice.rules.Species;
import it.unipi.monstertamers.encounterservice.rules.SpeciesCatalog;
import it.unipi.monstertamers.encounterservice.rules.Stats;
import it.unipi.monstertamers.encounterservice.rules.Tiers;

/**
 * Draws rarity from the tier weights, then a species uniformly within that rarity, then three independent uniform
 * jitters in {0,1,2}. {@link RandomGenerator#nextInt(int)} is unbiased; production wiring supplies a SecureRandom.
 */
@Component
public class SightingGenerator {

	public record Draw(Rarity rarity, Species species, Stats jitter) {
	}

	private final RandomGenerator random;

	public SightingGenerator(RandomGenerator random) {
		this.random = random;
	}

	public Draw draw(int tier) {
		int[] weights = Tiers.rarityWeights(tier);
		int roll = random.nextInt(100);
		Rarity rarity = null;
		int cumulative = 0;
		for (Rarity candidate : Rarity.values()) {
			cumulative += weights[candidate.ordinal()];
			if (roll < cumulative) {
				rarity = candidate;
				break;
			}
		}
		if (rarity == null) {
			throw new IllegalStateException("Rarity weights must sum to 100");
		}
		List<Species> pool = SpeciesCatalog.ofRarity(rarity);
		Species species = pool.get(random.nextInt(pool.size()));
		Stats jitter = new Stats(random.nextInt(3), random.nextInt(3), random.nextInt(3));
		return new Draw(rarity, species, jitter);
	}

}
