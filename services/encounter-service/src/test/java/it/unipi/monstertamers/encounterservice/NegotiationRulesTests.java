package it.unipi.monstertamers.encounterservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigInteger;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import it.unipi.monstertamers.encounterservice.rules.Axis;
import it.unipi.monstertamers.encounterservice.rules.Charter;
import it.unipi.monstertamers.encounterservice.rules.Habitat;
import it.unipi.monstertamers.encounterservice.rules.Met;
import it.unipi.monstertamers.encounterservice.rules.Negotiation;
import it.unipi.monstertamers.encounterservice.rules.NegotiationRules;
import it.unipi.monstertamers.encounterservice.rules.Outcome;
import it.unipi.monstertamers.encounterservice.rules.Rarity;
import it.unipi.monstertamers.encounterservice.rules.Species;
import it.unipi.monstertamers.encounterservice.rules.SpeciesCatalog;
import it.unipi.monstertamers.encounterservice.rules.Stats;
import it.unipi.monstertamers.encounterservice.rules.TeamMember;
import it.unipi.monstertamers.encounterservice.rules.Tiers;
import it.unipi.monstertamers.encounterservice.rules.Trait;

class NegotiationRulesTests {

	private static final Stats NO_JITTER = new Stats(0, 0, 0);

	private static TeamMember member(Species species) {
		return TeamMember.of(species, 1);
	}

	private static TeamMember member(Species species, int bond) {
		return TeamMember.of(species, bond);
	}

	private static List<TeamMember> starterTeam() {
		return List.of(member(SpeciesCatalog.MOSSGRUM), member(SpeciesCatalog.QUILLWICK),
				member(SpeciesCatalog.GLIMMOTH));
	}

	private static Species synthetic(String name, Habitat habitat, Stats base, Trait trait) {
		return new Species(UUID.nameUUIDFromBytes(name.getBytes(java.nio.charset.StandardCharsets.UTF_8)), name,
				habitat, base, trait, Rarity.COMMON);
	}

	// --- Catalogue -----------------------------------------------------------------------------------------

	@Test
	void catalogueHasExactlyTheTenOfficialSpecies() {
		record Row(String name, Habitat habitat, int f, int c, int e, Trait trait, Rarity rarity) {
		}
		List<Row> rows = List.of(
				new Row("Mossgrum", Habitat.MARSH, 6, 2, 4, Trait.STEADFAST, Rarity.COMMON),
				new Row("Quillwick", Habitat.CANOPY, 2, 6, 4, Trait.MIRROR, Rarity.COMMON),
				new Row("Glimmoth", Habitat.CAVERN, 2, 4, 7, Trait.SWAY_FORCE, Rarity.COMMON),
				new Row("Dunekit", Habitat.DUNES, 5, 5, 3, Trait.PACK, Rarity.COMMON),
				new Row("Cragmaw", Habitat.CLIFF, 8, 3, 2, Trait.KEYSTONE, Rarity.UNCOMMON),
				new Row("Thrumlark", Habitat.CLIFF, 3, 7, 5, Trait.SWAY_EMPATHY, Rarity.UNCOMMON),
				new Row("Bogwhisper", Habitat.MARSH, 2, 5, 8, Trait.PACK, Rarity.UNCOMMON),
				new Row("Veilfang", Habitat.CANOPY, 7, 6, 3, Trait.SWAY_CUNNING, Rarity.RARE),
				new Row("Hollowstag", Habitat.CAVERN, 6, 4, 8, Trait.KEYSTONE, Rarity.RARE),
				new Row("Saltwyrm", Habitat.DUNES, 9, 5, 4, Trait.STEADFAST, Rarity.RARE));
		assertThat(SpeciesCatalog.all()).hasSize(10);
		for (Row row : rows) {
			Species species = SpeciesCatalog.findByName(row.name()).orElseThrow();
			assertThat(species.habitat()).as(row.name()).isEqualTo(row.habitat());
			assertThat(species.base()).as(row.name()).isEqualTo(new Stats(row.f(), row.c(), row.e()));
			assertThat(species.trait()).as(row.name()).isEqualTo(row.trait());
			assertThat(species.rarity()).as(row.name()).isEqualTo(row.rarity());
		}
		assertThat(SpeciesCatalog.ofRarity(Rarity.COMMON)).hasSize(4);
		assertThat(SpeciesCatalog.ofRarity(Rarity.UNCOMMON)).hasSize(3);
		assertThat(SpeciesCatalog.ofRarity(Rarity.RARE)).hasSize(3);
		assertThat(SpeciesCatalog.all().stream().map(Species::id).distinct()).hasSize(10);
	}

	@Test
	void speciesIdsMatchCollectionSeededCatalogue() {
		assertThat(SpeciesCatalog.MOSSGRUM.id()).hasToString("10000000-0000-4000-8000-000000000001");
		assertThat(SpeciesCatalog.GLIMMOTH.id()).hasToString("10000000-0000-4000-8000-000000000003");
		assertThat(SpeciesCatalog.SALTWYRM.id()).hasToString("10000000-0000-4000-8000-00000000000a");
		assertThat(SpeciesCatalog.require(SpeciesCatalog.HOLLOWSTAG.id())).isSameAs(SpeciesCatalog.HOLLOWSTAG);
	}

	@Test
	void everyHabitatHasExactlyTwoSpeciesAndTraitDirectionsAreOfficial() {
		for (Habitat habitat : Habitat.values()) {
			assertThat(SpeciesCatalog.all().stream().filter(s -> s.habitat() == habitat)).hasSize(2);
		}
		for (Trait trait : List.of(Trait.MIRROR, Trait.SWAY_FORCE, Trait.SWAY_CUNNING, Trait.SWAY_EMPATHY)) {
			assertThat(trait.isWildTrait()).as(trait.name()).isTrue();
			assertThat(trait.isTeamTrait()).as(trait.name()).isFalse();
		}
		for (Trait trait : List.of(Trait.STEADFAST, Trait.PACK, Trait.KEYSTONE)) {
			assertThat(trait.isTeamTrait()).as(trait.name()).isTrue();
			assertThat(trait.isWildTrait()).as(trait.name()).isFalse();
		}
	}

	// --- Golden fixtures F01-F04 -------------------------------------------------------------------------------

	@Test
	void f01StarterTeamVersusDunekitTier1IsAccord() {
		Negotiation result = NegotiationRules.resolve(starterTeam(), Charter.DROVER, SpeciesCatalog.DUNEKIT, 1,
				NO_JITTER);

		assertThat(result.members().get(0).contribution()).isEqualTo(new Stats(9, 3, 6));
		assertThat(result.members().get(1).contribution()).isEqualTo(new Stats(2, 6, 4));
		assertThat(result.members().get(2).contribution()).isEqualTo(new Stats(2, 4, 7));
		assertThat(result.teamPower()).isEqualTo(new Stats(14, 13, 17));
		assertThat(result.demand()).isEqualTo(new Stats(12, 12, 7));
		assertThat(result.rawMet().count()).isEqualTo(3);
		assertThat(result.metCount()).isEqualTo(3);
		assertThat(result.flawlessMargin()).isFalse();
		assertThat(result.outcome()).isEqualTo(Outcome.ACCORD);
		assertThat(result.baseStanding()).isEqualTo(10);
		assertThat(result.captures()).isTrue();
	}

	@Test
	void f02StarterTeamVersusCragmawTier1IsTruce() {
		Negotiation result = NegotiationRules.resolve(starterTeam(), Charter.DROVER, SpeciesCatalog.CRAGMAW, 1,
				NO_JITTER);

		assertThat(result.teamPower()).isEqualTo(new Stats(14, 13, 17));
		assertThat(result.demand()).isEqualTo(new Stats(19, 7, 4));
		assertThat(result.rawMet()).isEqualTo(new Met(false, true, true));
		assertThat(result.deficits().force()).isEqualTo(5);
		assertThat(result.steadfastPresent()).isTrue();
		assertThat(result.steadfastForgiven()).isNull();
		assertThat(result.metCount()).isEqualTo(2);
		assertThat(result.outcome()).isEqualTo(Outcome.TRUCE);
		assertThat(result.baseStanding()).isEqualTo(3);
		assertThat(result.captures()).isFalse();
	}

	@Test
	void f03StarterTeamVersusSaltwyrmTier3IsRebuff() {
		Negotiation result = NegotiationRules.resolve(starterTeam(), Charter.DROVER, SpeciesCatalog.SALTWYRM, 3,
				NO_JITTER);

		assertThat(result.teamPower()).isEqualTo(new Stats(14, 13, 17));
		assertThat(result.demand()).isEqualTo(new Stats(35, 19, 15));
		assertThat(result.rawMet()).isEqualTo(new Met(false, false, true));
		assertThat(result.deficits()).isEqualTo(new Stats(21, 6, 0));
		assertThat(result.steadfastForgiven()).isNull();
		assertThat(result.metCount()).isEqualTo(1);
		assertThat(result.outcome()).isEqualTo(Outcome.REBUFF);
		assertThat(result.baseStanding()).isZero();
		assertThat(result.captures()).isFalse();
	}

	@Test
	void f04SaltwyrmLeadTeamVersusMossgrumTier1IsFlawlessAccord() {
		List<TeamMember> team = List.of(member(SpeciesCatalog.SALTWYRM), member(SpeciesCatalog.HOLLOWSTAG),
				member(SpeciesCatalog.BOGWHISPER));

		Negotiation result = NegotiationRules.resolve(team, Charter.DROVER, SpeciesCatalog.MOSSGRUM, 1, NO_JITTER);

		assertThat(result.members().get(0).contribution()).isEqualTo(new Stats(13, 7, 6));
		assertThat(result.members().get(1).contribution()).isEqualTo(new Stats(6, 4, 8));
		assertThat(result.members().get(2).contribution()).isEqualTo(new Stats(2, 5, 8));
		assertThat(result.teamPower()).isEqualTo(new Stats(22, 16, 22));
		assertThat(result.demand()).isEqualTo(new Stats(14, 4, 9));
		assertThat(result.rawMet()).isEqualTo(new Met(true, true, true));
		assertThat(result.flawlessMargin()).isTrue();
		assertThat(result.outcome()).isEqualTo(Outcome.FLAWLESS_ACCORD);
		assertThat(result.baseStanding()).isEqualTo(15);
		assertThat(result.captures()).isTrue();
	}

	// --- Trait/order fixtures T01-T13 ---------------------------------------------------------------------------

	@ParameterizedTest
	@CsvSource({ "1,0", "2,0", "3,1", "4,1", "5,2" })
	void t01BondBonusIsFloorBondMinusOneOverTwo(int bond, int expected) {
		assertThat(NegotiationRules.bondBonus(bond)).isEqualTo(expected);
	}

	@Test
	void t01BondBonusIsAddedAfterLeadFloorAndNeverScaled() {
		// Mossgrum Lead at Bond 5: floor(1.5 x base) (9,3,6) then +2 on each axis, not 1.5 x 2.
		Negotiation result = NegotiationRules.resolve(List.of(member(SpeciesCatalog.MOSSGRUM, 5)), Charter.MEDIATOR,
				SpeciesCatalog.DUNEKIT, 1, NO_JITTER);
		assertThat(result.members().get(0).afterLeadWeighting()).isEqualTo(new Stats(9, 3, 6));
		assertThat(result.members().get(0).bondBonus()).isEqualTo(2);
		assertThat(result.members().get(0).contribution()).isEqualTo(new Stats(11, 5, 8));
		assertThat(result.teamPower()).isEqualTo(new Stats(11, 5, 9));
		assertThatThrownBy(() -> NegotiationRules.bondBonus(0)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> NegotiationRules.bondBonus(6)).isInstanceOf(IllegalArgumentException.class);
	}

	@ParameterizedTest
	@CsvSource({ "3,4", "4,6", "5,7" })
	void t02LeadFloorsOnePointFiveTimesBase(int base, int expected) {
		assertThat(NegotiationRules.leadWeighted(base)).isEqualTo(expected);
	}

	@ParameterizedTest
	@CsvSource({ "0,1", "29,1", "30,2", "119,2", "120,3", "121,3" })
	void t03StandingMapsToRank(String standing, int rank) {
		assertThat(Tiers.rankFor(new BigInteger(standing))).isEqualTo(rank);
	}

	@Test
	void t04SteadfastForgivesForceDeficitOfOneButNeverBecomesFlawless() {
		Negotiation result = NegotiationRules.resolve(starterTeam(), Charter.DROVER, SpeciesCatalog.MOSSGRUM, 1,
				new Stats(1, 0, 0));

		assertThat(result.teamPower()).isEqualTo(new Stats(14, 13, 17));
		assertThat(result.demand()).isEqualTo(new Stats(15, 4, 9));
		assertThat(result.rawMet()).isEqualTo(new Met(false, true, true));
		assertThat(result.deficits().force()).isEqualTo(1);
		assertThat(result.steadfastForgiven()).isEqualTo(Axis.FORCE);
		assertThat(result.met()).isEqualTo(new Met(true, true, true));
		assertThat(result.flawlessMargin()).isFalse();
		assertThat(result.outcome()).isEqualTo(Outcome.ACCORD);
		assertThat(result.outcome()).isNotEqualTo(Outcome.FLAWLESS_ACCORD);
	}

	@Test
	void t05PackGivesBogwhisperOnePerAxisForMarshTeammate() {
		Negotiation result = NegotiationRules.resolve(
				List.of(member(SpeciesCatalog.MOSSGRUM), member(SpeciesCatalog.BOGWHISPER)), Charter.DROVER,
				SpeciesCatalog.DUNEKIT, 1, NO_JITTER);

		assertThat(result.members().get(1).packBonus()).isEqualTo(1);
		assertThat(result.members().get(1).contribution()).isEqualTo(new Stats(3, 6, 9));
		assertThat(result.members().get(0).packBonus()).isZero();
		assertThat(result.teamPower()).isEqualTo(new Stats(13, 9, 15));
	}

	@Test
	void t06KeystoneLeadFloorsThenAddsOneAndCharterOnce() {
		Negotiation result = NegotiationRules.resolve(List.of(member(SpeciesCatalog.CRAGMAW)), Charter.DROVER,
				SpeciesCatalog.DUNEKIT, 1, NO_JITTER);

		assertThat(result.members().get(0).afterLeadWeighting()).isEqualTo(new Stats(12, 4, 3));
		assertThat(result.members().get(0).keystoneBonus()).isEqualTo(1);
		assertThat(result.teamPower()).isEqualTo(new Stats(14, 5, 4));
	}

	@Test
	void keystoneDoesNothingForNonLead() {
		Negotiation result = NegotiationRules.resolve(
				List.of(member(SpeciesCatalog.MOSSGRUM), member(SpeciesCatalog.CRAGMAW)), Charter.WAYFINDER,
				SpeciesCatalog.DUNEKIT, 1, NO_JITTER);
		assertThat(result.members().get(1).keystoneBonus()).isZero();
		assertThat(result.members().get(1).contribution()).isEqualTo(new Stats(8, 3, 2));
		assertThat(result.teamPower()).isEqualTo(new Stats(17, 7, 8));
	}

	@Test
	void t07WildMirrorAddsTwoToHighestAxis() {
		Negotiation result = NegotiationRules.resolve(starterTeam(), Charter.DROVER, SpeciesCatalog.QUILLWICK, 1,
				NO_JITTER);

		assertThat(result.baseDemand()).isEqualTo(new Stats(4, 14, 9));
		assertThat(result.mirrorAxis()).isEqualTo(Axis.CUNNING);
		assertThat(result.demand()).isEqualTo(new Stats(4, 16, 9));
	}

	@Test
	void t08WildSwaySubtractsThreeFromNamedAxis() {
		Negotiation result = NegotiationRules.resolve(starterTeam(), Charter.DROVER, SpeciesCatalog.GLIMMOTH, 1,
				NO_JITTER);

		assertThat(result.baseDemand()).isEqualTo(new Stats(4, 9, 16));
		assertThat(result.swayAxis()).isEqualTo(Axis.FORCE);
		assertThat(result.demand()).isEqualTo(new Stats(1, 9, 16));
	}

	@Test
	void t09TraitBoundaryHelpers() {
		// Mirror with all axes tied picks Force before Cunning before Empathy.
		Species tiedMirror = synthetic("TiedMirror", Habitat.MARSH, new Stats(5, 5, 5), Trait.MIRROR);
		Negotiation mirror = NegotiationRules.resolve(List.of(member(SpeciesCatalog.MOSSGRUM)), Charter.DROVER,
				tiedMirror, 2, NO_JITTER);
		assertThat(mirror.baseDemand()).isEqualTo(new Stats(15, 15, 15));
		assertThat(mirror.mirrorAxis()).isEqualTo(Axis.FORCE);
		assertThat(mirror.demand()).isEqualTo(new Stats(17, 15, 15));
		Negotiation cunningTie = NegotiationRules.resolve(List.of(member(SpeciesCatalog.MOSSGRUM)), Charter.DROVER,
				synthetic("CunningTie", Habitat.MARSH, new Stats(1, 5, 5), Trait.MIRROR), 2, NO_JITTER);
		assertThat(cunningTie.mirrorAxis()).isEqualTo(Axis.CUNNING);

		// Sway clamps a below-zero demand to zero.
		Species lowSway = synthetic("LowSway", Habitat.MARSH, new Stats(0, 0, 0), Trait.SWAY_EMPATHY);
		Negotiation sway = NegotiationRules.resolve(List.of(member(SpeciesCatalog.MOSSGRUM)), Charter.DROVER, lowSway,
				1, new Stats(1, 1, 2));
		assertThat(sway.baseDemand()).isEqualTo(new Stats(1, 1, 2));
		assertThat(sway.demand()).isEqualTo(new Stats(1, 1, 0));

		// Pack is capped at +2 per axis per Pack member.
		Species packA = synthetic("PackA", Habitat.CLIFF, new Stats(1, 1, 1), Trait.PACK);
		Species packB = synthetic("PackB", Habitat.CLIFF, new Stats(1, 1, 1), Trait.PACK);
		Species packC = synthetic("PackC", Habitat.CLIFF, new Stats(1, 1, 1), Trait.PACK);
		Species packD = synthetic("PackD", Habitat.CLIFF, new Stats(1, 1, 1), Trait.PACK);
		assertThat(NegotiationRules.resolve(List.of(member(packA), member(packB), member(packC)), Charter.DROVER,
				SpeciesCatalog.DUNEKIT, 1, NO_JITTER).members().stream().map(m -> m.packBonus()))
			.containsExactly(2, 2, 2);
		// A fourth teammate is rejected by the team-size bound, so the +2 cap is the effective maximum.
		assertThatThrownBy(() -> NegotiationRules.resolve(
				List.of(member(packA), member(packB), member(packC), member(packD)), Charter.DROVER,
				SpeciesCatalog.DUNEKIT, 1, NO_JITTER)).isInstanceOf(IllegalArgumentException.class);

		// Steadfast with equal smallest eligible deficits forgives only one axis: Force first.
		Species steadfast = synthetic("SteadfastFixture", Habitat.MARSH, new Stats(1, 1, 1), Trait.STEADFAST);
		Species wild = synthetic("EqualDeficits", Habitat.CLIFF, new Stats(0, 0, 0), Trait.PACK);
		// Power for a Lead (1,1,1) with Wayfinder: floor(1.5)=1 -> (1,2,1); jitter makes demand (2,3,3): deficits 1,1,2.
		Negotiation tie = NegotiationRules.resolve(List.of(member(steadfast)), Charter.WAYFINDER, wild, 1,
				new Stats(2, 2, 2));
		assertThat(tie.teamPower()).isEqualTo(new Stats(1, 2, 1));
		assertThat(tie.demand()).isEqualTo(new Stats(2, 2, 2));
		assertThat(tie.deficits()).isEqualTo(new Stats(1, 0, 1));
		assertThat(tie.steadfastForgiven()).isEqualTo(Axis.FORCE);
		assertThat(tie.met()).isEqualTo(new Met(true, true, false));
		assertThat(tie.outcome()).isEqualTo(Outcome.TRUCE);
	}

	@Test
	void t10FlawlessBoundaryIsInclusiveAndIsolatedFromRawMet() {
		// Raw power (12,12,12) against demand (8,8,8): 24 = 24 passes the margin.
		assertThat(NegotiationRules.doubledPowerCoversTripledDemand(new Stats(12, 12, 12), new Stats(8, 8, 8))).isTrue();
		assertThat(NegotiationRules.classify(3, true)).isEqualTo(Outcome.FLAWLESS_ACCORD);
		// Raw power (12,12,11): all raw met but 22 < 24 keeps the ordinary Accord.
		assertThat(NegotiationRules.doubledPowerCoversTripledDemand(new Stats(12, 12, 11), new Stats(8, 8, 8))).isFalse();
		assertThat(NegotiationRules.classify(3, false)).isEqualTo(Outcome.ACCORD);
	}

	@Test
	void t11FlawlessTier2BaseStandingIsThirty() {
		assertThat(Outcome.FLAWLESS_ACCORD.baseStanding(2)).isEqualTo(30);
		assertThat(Outcome.FLAWLESS_ACCORD.baseStanding(1)).isEqualTo(15);
		assertThat(Outcome.FLAWLESS_ACCORD.baseStanding(3)).isEqualTo(45);
	}

	@Test
	void t12NoCaptureOutcomesPayBaseOnlyAndDoNotCapture() {
		assertThat(Outcome.TRUCE.baseStanding(3)).isEqualTo(9);
		assertThat(Outcome.REBUFF.baseStanding(3)).isZero();
		assertThat(Outcome.TRUCE.captures()).isFalse();
		assertThat(Outcome.REBUFF.captures()).isFalse();
		assertThat(Outcome.ACCORD.captures()).isTrue();
		assertThat(Outcome.FLAWLESS_ACCORD.captures()).isTrue();
	}

	@Test
	void t13TwoTierOneAccordsEachRecordBaseTenIndependentlyOfBond() {
		Negotiation first = NegotiationRules.resolve(starterTeam(), Charter.DROVER, SpeciesCatalog.DUNEKIT, 1,
				NO_JITTER);
		Negotiation second = NegotiationRules.resolve(starterTeam(), Charter.DROVER, SpeciesCatalog.DUNEKIT, 1,
				NO_JITTER);
		assertThat(first).isEqualTo(second);
		// Standing 30 + 10 + 15 (second adds the Collection-attested +5) is settled elsewhere; the rule base stays 10.
		assertThat(first.baseStanding() + second.baseStanding()).isEqualTo(20);
	}

	// --- Raw/effective masks, outcome table and formulas ----------------------------------------------------------

	@ParameterizedTest
	@CsvSource({
			"false,false,false,0,REBUFF", "true,false,false,1,REBUFF", "false,true,false,1,REBUFF",
			"false,false,true,1,REBUFF", "true,true,false,2,TRUCE", "true,false,true,2,TRUCE",
			"false,true,true,2,TRUCE", "true,true,true,3,ACCORD" })
	void effectiveMetCountSelectsOrdinaryOutcome(boolean f, boolean c, boolean e, int count, Outcome expected) {
		Met met = new Met(f, c, e);
		assertThat(met.count()).isEqualTo(count);
		assertThat(NegotiationRules.classify(met.count(), false)).isEqualTo(expected);
	}

	@Test
	void steadfastLiftsRawTwoToAccordWhenDeficitIsWithinTwoAndLeavesRawMaskIntact() {
		Species steadfast = synthetic("SteadfastB", Habitat.MARSH, new Stats(6, 2, 4), Trait.STEADFAST);
		Species plain = synthetic("PlainB", Habitat.MARSH, new Stats(6, 2, 4), Trait.PACK);
		// Wild base (4,0,0) at Tier 1 scales to (9,0,0); jitter (2,0,0) gives demand (11,0,0).
		Species wild = synthetic("WildTarget", Habitat.CLIFF, new Stats(4, 0, 0), Trait.PACK);

		Negotiation forgiven = NegotiationRules.resolve(List.of(member(steadfast)), Charter.DROVER, wild, 1,
				new Stats(2, 0, 0));
		assertThat(forgiven.teamPower()).isEqualTo(new Stats(10, 3, 6));
		assertThat(forgiven.demand()).isEqualTo(new Stats(11, 0, 0));
		assertThat(forgiven.rawMet()).isEqualTo(new Met(false, true, true));
		assertThat(forgiven.met()).isEqualTo(new Met(true, true, true));
		assertThat(forgiven.outcome()).isEqualTo(Outcome.ACCORD);

		Negotiation blocked = NegotiationRules.resolve(List.of(member(plain)), Charter.DROVER, wild, 1,
				new Stats(2, 0, 0));
		assertThat(blocked.steadfastPresent()).isFalse();
		assertThat(blocked.rawMet()).isEqualTo(new Met(false, true, true));
		assertThat(blocked.outcome()).isEqualTo(Outcome.TRUCE);
	}

	@Test
	void steadfastChoiceCoversAllRawMasksAndTieOrder() {
		Stats eligible = new Stats(1, 1, 1);
		for (int mask = 0; mask < 8; mask++) {
			Met raw = new Met((mask & 1) != 0, (mask & 2) != 0, (mask & 4) != 0);
			Axis chosen = NegotiationRules.steadfastChoice(raw, eligible);
			if (raw.count() == 3) {
				assertThat(chosen).as("mask %d", mask).isNull();
			}
			else {
				Axis firstFailed = !raw.force() ? Axis.FORCE : !raw.cunning() ? Axis.CUNNING : Axis.EMPATHY;
				assertThat(chosen).as("mask %d", mask).isEqualTo(firstFailed);
			}
		}
		Met allFailed = new Met(false, false, false);
		assertThat(NegotiationRules.steadfastChoice(allFailed, new Stats(2, 1, 1))).isEqualTo(Axis.CUNNING);
		assertThat(NegotiationRules.steadfastChoice(allFailed, new Stats(3, 2, 5))).isEqualTo(Axis.CUNNING);
		assertThat(NegotiationRules.steadfastChoice(allFailed, new Stats(3, 4, 5))).isNull();
		assertThat(NegotiationRules.highestAxis(new Stats(4, 4, 4))).isEqualTo(Axis.FORCE);
		assertThat(NegotiationRules.highestAxis(new Stats(3, 4, 4))).isEqualTo(Axis.CUNNING);
		assertThat(NegotiationRules.highestAxis(new Stats(3, 4, 5))).isEqualTo(Axis.EMPATHY);
	}

	@Test
	void steadfastForgivesOnlyOneAxisEvenWhenTwoAreEligible() {
		Species steadfast = synthetic("SteadfastC", Habitat.MARSH, new Stats(2, 2, 2), Trait.STEADFAST);
		// Lead (3,3,3) with Drover -> (4,3,3). Demand zero base + jitter (2,2,2) = (2,2,2) -> all met; use bigger wild.
		Species wild = synthetic("WildTwoDeficits", Habitat.CLIFF, new Stats(5, 5, 5), Trait.PACK);
		// scaled floor(3*5*80/100)=12 each; jitter (0,0,0) -> demand (12,12,12); deficits (8,9,9): none eligible.
		Negotiation none = NegotiationRules.resolve(List.of(member(steadfast)), Charter.DROVER, wild, 1, NO_JITTER);
		assertThat(none.steadfastForgiven()).isNull();
		// Make deficits (1,2,x): wild base (2,2,2): scaled 4 each; power Lead (3,3,3)+Drover = (4,3,3); demand (4,4,4)+... jitter 0.
		Species smallWild = synthetic("SmallWild", Habitat.CLIFF, new Stats(2, 2, 2), Trait.PACK);
		Negotiation two = NegotiationRules.resolve(List.of(member(steadfast)), Charter.DROVER, smallWild, 1,
				new Stats(0, 1, 2));
		// demand (4,5,6); power (4,3,3): deficits (0,2,3) -> only Cunning eligible (2).
		assertThat(two.deficits()).isEqualTo(new Stats(0, 2, 3));
		assertThat(two.steadfastForgiven()).isEqualTo(Axis.CUNNING);
		assertThat(two.met()).isEqualTo(new Met(true, true, false));
		// Both deficits 1 and 2 eligible: choose the smallest (1) only.
		Negotiation both = NegotiationRules.resolve(List.of(member(steadfast)), Charter.DROVER, smallWild, 1,
				new Stats(0, 1, 0));
		assertThat(both.deficits()).isEqualTo(new Stats(0, 2, 1));
		assertThat(both.steadfastForgiven()).isEqualTo(Axis.EMPATHY);
		assertThat(both.met()).isEqualTo(new Met(true, false, true));
		assertThat(both.outcome()).isEqualTo(Outcome.TRUCE);
	}

	@Test
	void wildSteadfastPackKeystoneAndTeamMirrorSwayHaveNoCrossDirectionEffect() {
		// Wild Steadfast/Pack/Keystone leave demand at the base-demand values.
		for (Species wild : List.of(SpeciesCatalog.SALTWYRM, SpeciesCatalog.DUNEKIT, SpeciesCatalog.CRAGMAW)) {
			Negotiation result = NegotiationRules.resolve(starterTeam(), Charter.DROVER, wild, 1, NO_JITTER);
			assertThat(result.demand()).as(wild.name()).isEqualTo(result.baseDemand());
			assertThat(result.mirrorAxis()).isNull();
			assertThat(result.swayAxis()).isNull();
		}
		// Team Quillwick (Mirror) and Glimmoth (Sway) contribute only their bases.
		Negotiation team = NegotiationRules.resolve(
				List.of(member(SpeciesCatalog.DUNEKIT), member(SpeciesCatalog.QUILLWICK),
						member(SpeciesCatalog.GLIMMOTH)),
				Charter.MEDIATOR, SpeciesCatalog.MOSSGRUM, 1, NO_JITTER);
		assertThat(team.members().get(1).contribution()).isEqualTo(SpeciesCatalog.QUILLWICK.base());
		assertThat(team.members().get(2).contribution()).isEqualTo(SpeciesCatalog.GLIMMOTH.base());
	}

	@Test
	void multipleSteadfastMembersDoNotStack() {
		List<TeamMember> team = List.of(member(SpeciesCatalog.MOSSGRUM), member(SpeciesCatalog.SALTWYRM));
		// Lead Mossgrum (9,3,6) + Saltwyrm (9,5,4) + Drover = (19,8,10); Cragmaw tier 2 base (24,9,6)+jitter.
		Negotiation result = NegotiationRules.resolve(team, Charter.DROVER, SpeciesCatalog.CRAGMAW, 2,
				new Stats(0, 0, 0));
		assertThat(result.teamPower()).isEqualTo(new Stats(19, 8, 10));
		assertThat(result.demand()).isEqualTo(new Stats(24, 9, 6));
		// Force deficit 5 and Cunning deficit 1: smallest eligible (Cunning, 1) only.
		assertThat(result.steadfastForgiven()).isEqualTo(Axis.CUNNING);
		assertThat(result.met()).isEqualTo(new Met(false, true, true));
		assertThat(result.outcome()).isEqualTo(Outcome.TRUCE);
	}

	@Test
	void jitterIsAddedAfterFloorAndNeverScaled() {
		for (int tier = 1; tier <= 3; tier++) {
			for (int jitter = 0; jitter <= 2; jitter++) {
				int base = 7;
				int expected = (3 * base * Tiers.difficultyPercent(tier)) / 100 + jitter;
				Stats demand = NegotiationRules.baseDemand(new Stats(base, base, base), tier,
						new Stats(jitter, jitter, jitter));
				assertThat(demand.force()).isEqualTo(expected);
			}
		}
		assertThat(NegotiationRules.scaledDemand(6, 1)).isEqualTo(14);
		assertThat(NegotiationRules.scaledDemand(9, 3)).isEqualTo(35);
	}

	@Test
	void teamIsValidatedOneToThreeDistinctMembers() {
		assertThatThrownBy(() -> NegotiationRules.resolve(List.of(), Charter.DROVER, SpeciesCatalog.DUNEKIT, 1,
				NO_JITTER)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> NegotiationRules.resolve(
				List.of(member(SpeciesCatalog.MOSSGRUM), member(SpeciesCatalog.MOSSGRUM)), Charter.DROVER,
				SpeciesCatalog.DUNEKIT, 1, NO_JITTER)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> NegotiationRules.resolve(starterTeam(), Charter.DROVER, SpeciesCatalog.DUNEKIT, 4,
				NO_JITTER)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> NegotiationRules.resolve(starterTeam(), Charter.DROVER, SpeciesCatalog.DUNEKIT, 1,
				new Stats(3, 0, 0))).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void charterAddsOnePerAxisOnceAfterSummingMembers() {
		for (Charter charter : Charter.values()) {
			Negotiation result = NegotiationRules.resolve(starterTeam(), charter, SpeciesCatalog.DUNEKIT, 1,
					NO_JITTER);
			Stats expected = new Stats(13, 13, 17).with(charter.axis(), new Stats(13, 13, 17).get(charter.axis()) + 1);
			assertThat(result.memberSum()).isEqualTo(new Stats(13, 13, 17));
			assertThat(result.teamPower()).isEqualTo(expected);
		}
	}

	@Test
	void tierDifficultyRankUnlockAndRarityWeightsAreOfficial() {
		assertThat(List.of(Tiers.difficultyPercent(1), Tiers.difficultyPercent(2), Tiers.difficultyPercent(3)))
			.containsExactly(80, 100, 130);
		assertThat(List.of(Tiers.minimumRank(1), Tiers.minimumRank(2), Tiers.minimumRank(3))).containsExactly(1, 2, 3);
		assertThat(Tiers.rarityWeights(1)).containsExactly(70, 30, 0);
		assertThat(Tiers.rarityWeights(2)).containsExactly(30, 50, 20);
		assertThat(Tiers.rarityWeights(3)).containsExactly(0, 30, 70);
		assertThat(Outcome.FLAWLESS_ACCORD.baseStanding(2) + Outcome.ACCORD.baseStanding(2)).isEqualTo(50);
		assertThat(List.of(Outcome.TRUCE.baseStanding(1), Outcome.TRUCE.baseStanding(2), Outcome.TRUCE.baseStanding(3)))
			.containsExactly(3, 6, 9);
	}

}
