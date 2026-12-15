package it.unipi.monstertamers.encounterservice.rules;

import java.math.BigInteger;

/** Tier difficulty, rank unlock and rarity weights (rules section 5.1) plus Rank derivation (section 3.3). */
public final class Tiers {

	private static final BigInteger RANK_2 = BigInteger.valueOf(30);
	private static final BigInteger RANK_3 = BigInteger.valueOf(120);

	private Tiers() {
	}

	public static void requireTier(int tier) {
		if (tier < 1 || tier > 3) {
			throw new IllegalArgumentException("Tier must be 1-3");
		}
	}

	public static int difficultyPercent(int tier) {
		requireTier(tier);
		return switch (tier) {
			case 1 -> 80;
			case 2 -> 100;
			default -> 130;
		};
	}

	public static int minimumRank(int tier) {
		requireTier(tier);
		return tier;
	}

	/** Common / Uncommon / Rare weights in percent; they always sum to 100. */
	public static int[] rarityWeights(int tier) {
		requireTier(tier);
		return switch (tier) {
			case 1 -> new int[] { 70, 30, 0 };
			case 2 -> new int[] { 30, 50, 20 };
			default -> new int[] { 0, 30, 70 };
		};
	}

	public static int rankFor(BigInteger standing) {
		if (standing.signum() < 0) {
			throw new IllegalArgumentException("Standing cannot be negative");
		}
		return standing.compareTo(RANK_3) >= 0 ? 3 : standing.compareTo(RANK_2) >= 0 ? 2 : 1;
	}

}
