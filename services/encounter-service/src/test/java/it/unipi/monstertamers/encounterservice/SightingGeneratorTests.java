package it.unipi.monstertamers.encounterservice;

import static org.assertj.core.api.Assertions.assertThat;

import java.security.SecureRandom;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.random.RandomGenerator;

import org.junit.jupiter.api.Test;

import it.unipi.monstertamers.encounterservice.rules.Rarity;
import it.unipi.monstertamers.encounterservice.rules.Species;
import it.unipi.monstertamers.encounterservice.rules.SpeciesCatalog;
import it.unipi.monstertamers.encounterservice.rules.Tiers;
import it.unipi.monstertamers.encounterservice.service.SightingGenerator;

class SightingGeneratorTests {

	/** Replays scripted values so the draw order (rarity, species, jitter x3) can be asserted exactly. */
	private static RandomGenerator scripted(int... values) {
		return new RandomGenerator() {
			private int index;

			@Override
			public long nextLong() {
				throw new UnsupportedOperationException();
			}

			@Override
			public int nextInt(int bound) {
				int value = values[index++];
				assertThat(value).isLessThan(bound);
				return value;
			}
		};
	}

	@Test
	void drawsRarityByTierWeightsThenUniformSpeciesThenThreeIndependentJitters() {
		// Tier 1: roll 69 is still Common (0-69); species index 3 of the four Commons is Dunekit.
		var common = new SightingGenerator(scripted(69, 3, 0, 1, 2)).draw(1);
		assertThat(common.rarity()).isEqualTo(Rarity.COMMON);
		assertThat(common.species()).isEqualTo(SpeciesCatalog.DUNEKIT);
		assertThat(common.jitter().force()).isZero();
		assertThat(common.jitter().cunning()).isEqualTo(1);
		assertThat(common.jitter().empathy()).isEqualTo(2);
		// Roll 70 crosses to Uncommon at Tier 1; Tier 1 never yields Rare (roll 99 is Uncommon).
		assertThat(new SightingGenerator(scripted(70, 0, 0, 0, 0)).draw(1).rarity()).isEqualTo(Rarity.UNCOMMON);
		assertThat(new SightingGenerator(scripted(99, 2, 0, 0, 0)).draw(1).species()).isEqualTo(SpeciesCatalog.BOGWHISPER);
		// Tier 2: 0-29 Common, 30-79 Uncommon, 80-99 Rare.
		assertThat(new SightingGenerator(scripted(29, 0, 0, 0, 0)).draw(2).rarity()).isEqualTo(Rarity.COMMON);
		assertThat(new SightingGenerator(scripted(30, 0, 0, 0, 0)).draw(2).rarity()).isEqualTo(Rarity.UNCOMMON);
		assertThat(new SightingGenerator(scripted(79, 0, 0, 0, 0)).draw(2).rarity()).isEqualTo(Rarity.UNCOMMON);
		assertThat(new SightingGenerator(scripted(80, 2, 0, 0, 0)).draw(2).species()).isEqualTo(SpeciesCatalog.SALTWYRM);
		// Tier 3: 0-29 Uncommon, 30-99 Rare; Common is impossible.
		assertThat(new SightingGenerator(scripted(0, 0, 0, 0, 0)).draw(3).rarity()).isEqualTo(Rarity.UNCOMMON);
		assertThat(new SightingGenerator(scripted(29, 0, 0, 0, 0)).draw(3).rarity()).isEqualTo(Rarity.UNCOMMON);
		assertThat(new SightingGenerator(scripted(30, 0, 0, 0, 0)).draw(3).rarity()).isEqualTo(Rarity.RARE);
	}

	@Test
	void secureRandomSamplingStaysWithinTierWeightsAndJitterSupport() {
		var generator = new SightingGenerator(new SecureRandom());
		for (int tier = 1; tier <= 3; tier++) {
			Map<Rarity, Integer> counts = new EnumMap<>(Rarity.class);
			Set<Integer> jitters = new HashSet<>();
			Set<Species> species = new HashSet<>();
			int samples = 6000;
			for (int sample = 0; sample < samples; sample++) {
				var draw = generator.draw(tier);
				counts.merge(draw.rarity(), 1, Integer::sum);
				species.add(draw.species());
				jitters.add(draw.jitter().force());
				jitters.add(draw.jitter().cunning());
				jitters.add(draw.jitter().empathy());
			}
			int[] weights = Tiers.rarityWeights(tier);
			for (Rarity rarity : Rarity.values()) {
				int count = counts.getOrDefault(rarity, 0);
				if (weights[rarity.ordinal()] == 0) {
					assertThat(count).as("tier %d %s", tier, rarity).isZero();
				}
				else {
					double expected = samples * weights[rarity.ordinal()] / 100.0;
					assertThat((double) count).as("tier %d %s", tier, rarity).isBetween(expected * 0.85, expected * 1.15);
				}
			}
			assertThat(jitters).containsExactlyInAnyOrder(0, 1, 2);
			assertThat(species).allMatch(candidate -> weights[candidate.rarity().ordinal()] > 0);
		}
	}

}
