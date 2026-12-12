package it.unipi.monstertamers.encounterservice.rules;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Pure implementation of the rules v1.0 calculation. All arithmetic is integer; the 1.5 Lead multiplier and the tier
 * percentage are applied with exact floor division, never binary floating point.
 */
public final class NegotiationRules {

	public static final String RULES_VERSION = "v1.0";
	public static final int MAX_TEAM_SIZE = 3;
	public static final int PACK_CAP_PER_AXIS = 2;
	public static final int MIRROR_BONUS = 2;
	public static final int SWAY_REDUCTION = 3;
	public static final int MAX_STEADFAST_DEFICIT = 2;

	private NegotiationRules() {
	}

	/** floor((Bond - 1) / 2): Bonds 1/2 give 0, 3/4 give 1, 5 gives 2. */
	public static int bondBonus(int bond) {
		if (bond < 1 || bond > 5) {
			throw new IllegalArgumentException("Bond must be 1-5");
		}
		return (bond - 1) / 2;
	}

	/** floor(1.5 x base) computed exactly as floor(3 x base / 2). */
	public static int leadWeighted(int base) {
		return Math.floorDiv(3 * base, 2);
	}

	/** floor(3 x wildBase x tierPercentage / 100), before jitter. */
	public static int scaledDemand(int wildBase, int tier) {
		return Math.floorDiv(3 * wildBase * Tiers.difficultyPercent(tier), 100);
	}

	public static Stats scaledDemand(Stats wildBase, int tier) {
		return new Stats(scaledDemand(wildBase.force(), tier), scaledDemand(wildBase.cunning(), tier),
				scaledDemand(wildBase.empathy(), tier));
	}

	/** floor(3 x wildBase x percent / 100) + jitter; jitter is added after the floor and never scaled. */
	public static Stats baseDemand(Stats wildBase, int tier, Stats jitter) {
		return scaledDemand(wildBase, tier).plus(jitter);
	}

	public static Outcome classify(int effectiveMetCount, boolean flawlessEligible) {
		if (effectiveMetCount == 3) {
			return flawlessEligible ? Outcome.FLAWLESS_ACCORD : Outcome.ACCORD;
		}
		return effectiveMetCount == 2 ? Outcome.TRUCE : Outcome.REBUFF;
	}

	public static Negotiation resolve(List<TeamMember> team, Charter charter, Species wild, int tier, Stats jitter) {
		validate(team, charter, wild, tier, jitter);

		// Steps 2-7: per-member contribution.
		List<MemberTrace> members = new ArrayList<>(team.size());
		for (int index = 0; index < team.size(); index++) {
			members.add(contribution(team, index));
		}

		// Step 8: sum; step 9: Charter once on the total.
		Stats sum = new Stats(0, 0, 0);
		for (MemberTrace member : members) {
			sum = sum.plus(member.contribution());
		}
		Axis charterAxis = charter.axis();
		Stats teamPower = sum.with(charterAxis, sum.get(charterAxis) + 1);

		// Steps 10-11: wild demand from wild base attributes only.
		int percent = Tiers.difficultyPercent(tier);
		Stats scaled = scaledDemand(wild.base(), tier);
		Stats baseDemand = scaled.plus(jitter);
		Axis mirrorAxis = null;
		Axis swayAxis = null;
		Stats demand = baseDemand;
		if (wild.trait() == Trait.MIRROR) {
			mirrorAxis = highestAxis(baseDemand);
			demand = demand.with(mirrorAxis, demand.get(mirrorAxis) + MIRROR_BONUS);
		}
		else if (wild.trait().swayAxis() != null) {
			swayAxis = wild.trait().swayAxis();
			demand = demand.with(swayAxis, Math.max(0, baseDemand.get(swayAxis) - SWAY_REDUCTION));
		}

		// Steps 12-13: raw comparison and positive deficits, unchanged by any later step.
		Met raw = new Met(teamPower.force() >= demand.force(), teamPower.cunning() >= demand.cunning(),
				teamPower.empathy() >= demand.empathy());
		Stats deficits = new Stats(deficit(demand.force(), teamPower.force()),
				deficit(demand.cunning(), teamPower.cunning()), deficit(demand.empathy(), teamPower.empathy()));

		// Step 14: team Steadfast forgives at most one failed axis with deficit 1 or 2.
		boolean steadfast = team.stream().anyMatch(member -> member.trait() == Trait.STEADFAST);
		Axis forgiven = steadfast ? steadfastChoice(raw, deficits) : null;
		Met effective = forgiven == null ? raw : raw.with(forgiven, true);

		// Steps 15-16: classification and the Flawless upgrade.
		boolean margin = raw.count() == 3 && doubledPowerCoversTripledDemand(teamPower, demand);
		Outcome outcome = classify(effective.count(), margin);
		return new Negotiation(tier, List.copyOf(members), sum, charterAxis, teamPower, percent, scaled, jitter,
				baseDemand, mirrorAxis, swayAxis, demand, raw, deficits, steadfast, forgiven, effective,
				effective.count(), margin, outcome, outcome.baseStanding(tier), outcome.captures());
	}

	private static MemberTrace contribution(List<TeamMember> team, int index) {
		TeamMember member = team.get(index);
		boolean lead = index == 0;
		Stats base = member.base();
		Stats weighted = lead
				? new Stats(leadWeighted(base.force()), leadWeighted(base.cunning()), leadWeighted(base.empathy()))
				: base;
		int bond = bondBonus(member.bond());
		Stats afterBond = weighted.plusEach(bond);
		int pack = 0;
		if (member.trait() == Trait.PACK) {
			int sharing = 0;
			for (int other = 0; other < team.size(); other++) {
				if (other != index && team.get(other).habitat() == member.habitat()) {
					sharing++;
				}
			}
			pack = Math.min(PACK_CAP_PER_AXIS, sharing);
		}
		Stats afterPack = afterBond.plusEach(pack);
		int keystone = lead && member.trait() == Trait.KEYSTONE ? 1 : 0;
		Stats contribution = afterPack.plusEach(keystone);
		return new MemberTrace(member.speciesId(), index, lead, base, weighted, bond, afterBond, pack, afterPack,
				keystone, contribution);
	}

	/** Highest axis; ties resolve Force, then Cunning, then Empathy. */
	public static Axis highestAxis(Stats stats) {
		Axis best = Axis.FORCE;
		for (Axis axis : Axis.values()) {
			if (stats.get(axis) > stats.get(best)) {
				best = axis;
			}
		}
		return best;
	}

	/** Smallest eligible deficit (1 or 2) among failed raw axes; ties Force, Cunning, Empathy. */
	public static Axis steadfastChoice(Met raw, Stats deficits) {
		Axis chosen = null;
		for (Axis axis : Axis.values()) {
			int deficit = deficits.get(axis);
			if (!raw.get(axis) && deficit >= 1 && deficit <= MAX_STEADFAST_DEFICIT
					&& (chosen == null || deficit < deficits.get(chosen))) {
				chosen = axis;
			}
		}
		return chosen;
	}

	public static boolean doubledPowerCoversTripledDemand(Stats power, Stats demand) {
		for (Axis axis : Axis.values()) {
			if (2 * power.get(axis) < 3 * demand.get(axis)) {
				return false;
			}
		}
		return true;
	}

	private static int deficit(int demand, int power) {
		return Math.max(0, demand - power);
	}

	private static void validate(List<TeamMember> team, Charter charter, Species wild, int tier, Stats jitter) {
		if (team == null || team.isEmpty() || team.size() > MAX_TEAM_SIZE) {
			throw new IllegalArgumentException("A team has one to three members");
		}
		Set<Object> seen = new HashSet<>();
		for (TeamMember member : team) {
			if (member == null || !seen.add(member.speciesId())) {
				throw new IllegalArgumentException("Team members must be distinct species");
			}
		}
		if (charter == null || wild == null || jitter == null) {
			throw new IllegalArgumentException("Charter, wild species and jitter are required");
		}
		Tiers.requireTier(tier);
		for (Axis axis : Axis.values()) {
			if (jitter.get(axis) < 0 || jitter.get(axis) > 2) {
				throw new IllegalArgumentException("Jitter must be 0-2 on every axis");
			}
		}
	}

}
