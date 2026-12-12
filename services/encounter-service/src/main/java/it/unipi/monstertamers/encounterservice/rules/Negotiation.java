package it.unipi.monstertamers.encounterservice.rules;

import java.util.List;

/** Complete, replayable trace of one negotiation (rules section 4.2 steps 1-16). */
public record Negotiation(
		int tier,
		List<MemberTrace> members,
		Stats memberSum,
		Axis charterAxis,
		Stats teamPower,
		int difficultyPercent,
		Stats scaledWildBase,
		Stats jitter,
		Stats baseDemand,
		Axis mirrorAxis,
		Axis swayAxis,
		Stats demand,
		Met rawMet,
		Stats deficits,
		boolean steadfastPresent,
		Axis steadfastForgiven,
		Met met,
		int metCount,
		boolean flawlessMargin,
		Outcome outcome,
		int baseStanding,
		boolean captures) {
}
