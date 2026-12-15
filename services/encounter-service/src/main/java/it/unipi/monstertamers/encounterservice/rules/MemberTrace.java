package it.unipi.monstertamers.encounterservice.rules;

import java.util.UUID;

/** Intermediate stages of one member's contribution, in the order of rules section 4.2 steps 2-7. */
public record MemberTrace(UUID speciesId, int position, boolean lead, Stats base, Stats afterLeadWeighting,
		int bondBonus, Stats afterBond, int packBonus, Stats afterPack, int keystoneBonus, Stats contribution) {
}
