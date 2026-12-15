package it.unipi.monstertamers.encounterservice.rules;

/** One boolean per axis (raw or effective comparison result). */
public record Met(boolean force, boolean cunning, boolean empathy) {

	public boolean get(Axis axis) {
		return switch (axis) {
			case FORCE -> force;
			case CUNNING -> cunning;
			case EMPATHY -> empathy;
		};
	}

	public Met with(Axis axis, boolean value) {
		return switch (axis) {
			case FORCE -> new Met(value, cunning, empathy);
			case CUNNING -> new Met(force, value, empathy);
			case EMPATHY -> new Met(force, cunning, value);
		};
	}

	public int count() {
		return (force ? 1 : 0) + (cunning ? 1 : 0) + (empathy ? 1 : 0);
	}

}
