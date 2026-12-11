package it.unipi.monstertamers.encounterservice.rules;

public enum Outcome {
	FLAWLESS_ACCORD(15, true), ACCORD(10, true), TRUCE(3, false), REBUFF(0, false);

	private final int standingPerTier;
	private final boolean capture;

	Outcome(int standingPerTier, boolean capture) {
		this.standingPerTier = standingPerTier;
		this.capture = capture;
	}

	/** Base Standing is 15/10/3/0 multiplied by the tier. */
	public int baseStanding(int tier) {
		return standingPerTier * tier;
	}

	/** Only the Accord family captures the wild species. */
	public boolean captures() {
		return capture;
	}
}
