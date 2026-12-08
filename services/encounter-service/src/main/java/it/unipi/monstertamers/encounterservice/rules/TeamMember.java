package it.unipi.monstertamers.encounterservice.rules;

import java.util.UUID;

/** A frozen team member: base attributes, habitat, trait and the actual committed Bond. */
public record TeamMember(UUID speciesId, Stats base, Habitat habitat, Trait trait, int bond) {

	public TeamMember {
		if (speciesId == null || base == null || habitat == null || trait == null) {
			throw new IllegalArgumentException("Team member fields are required");
		}
		if (bond < 1 || bond > 5) {
			throw new IllegalArgumentException("Bond must be 1-5");
		}
	}

	public static TeamMember of(Species species, int bond) {
		return new TeamMember(species.id(), species.base(), species.habitat(), species.trait(), bond);
	}

}
