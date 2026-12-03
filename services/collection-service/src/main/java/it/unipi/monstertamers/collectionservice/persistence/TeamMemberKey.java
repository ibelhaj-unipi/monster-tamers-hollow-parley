package it.unipi.monstertamers.collectionservice.persistence;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

public final class TeamMemberKey implements Serializable {

	private UUID team;

	private UUID ownedMonster;

	public TeamMemberKey() {
	}

	public TeamMemberKey(UUID team, UUID ownedMonster) {
		this.team = team;
		this.ownedMonster = ownedMonster;
	}

	@Override
	public boolean equals(Object other) {
		if (this == other) {
			return true;
		}
		if (!(other instanceof TeamMemberKey key)) {
			return false;
		}
		return Objects.equals(team, key.team) && Objects.equals(ownedMonster, key.ownedMonster);
	}

	@Override
	public int hashCode() {
		return Objects.hash(team, ownedMonster);
	}

}
