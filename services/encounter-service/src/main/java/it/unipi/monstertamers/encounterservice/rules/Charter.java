package it.unipi.monstertamers.encounterservice.rules;

/** One immutable Charter per player; its +1 is applied once to the summed team axis. */
public enum Charter {
	DROVER(Axis.FORCE), WAYFINDER(Axis.CUNNING), MEDIATOR(Axis.EMPATHY);

	private final Axis axis;

	Charter(Axis axis) {
		this.axis = axis;
	}

	public Axis axis() {
		return axis;
	}
}
