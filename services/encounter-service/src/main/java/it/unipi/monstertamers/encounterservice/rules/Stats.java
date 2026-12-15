package it.unipi.monstertamers.encounterservice.rules;

/** Immutable Force/Cunning/Empathy vector. */
public record Stats(int force, int cunning, int empathy) {

	public int get(Axis axis) {
		return switch (axis) {
			case FORCE -> force;
			case CUNNING -> cunning;
			case EMPATHY -> empathy;
		};
	}

	public Stats with(Axis axis, int value) {
		return switch (axis) {
			case FORCE -> new Stats(value, cunning, empathy);
			case CUNNING -> new Stats(force, value, empathy);
			case EMPATHY -> new Stats(force, cunning, value);
		};
	}

	public Stats plus(Stats other) {
		return new Stats(force + other.force, cunning + other.cunning, empathy + other.empathy);
	}

	public Stats plusEach(int amount) {
		return new Stats(force + amount, cunning + amount, empathy + amount);
	}

}
