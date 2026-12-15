package it.unipi.monstertamers.encounterservice.rules;

/**
 * Explicit traits (rules section 4.1). Mirror and the Sway traits act only on a wild creature; Steadfast, Pack and
 * Keystone act only on the player's team.
 */
public enum Trait {
	STEADFAST, MIRROR, SWAY_FORCE, SWAY_CUNNING, SWAY_EMPATHY, PACK, KEYSTONE;

	public boolean isWildTrait() {
		return this == MIRROR || this == SWAY_FORCE || this == SWAY_CUNNING || this == SWAY_EMPATHY;
	}

	public boolean isTeamTrait() {
		return this == STEADFAST || this == PACK || this == KEYSTONE;
	}

	/** The axis lowered by a Sway trait, or {@code null} for other traits. */
	public Axis swayAxis() {
		return switch (this) {
			case SWAY_FORCE -> Axis.FORCE;
			case SWAY_CUNNING -> Axis.CUNNING;
			case SWAY_EMPATHY -> Axis.EMPATHY;
			default -> null;
		};
	}
}
