package it.unipi.monstertamers.collectionservice.collection;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import it.unipi.monstertamers.collectionservice.persistence.OwnedMonster;

public final class PersonalCollectionDtos {
	private PersonalCollectionDtos() { }

	public record CollectionView(List<MonsterView> items) { }

	public record MonsterView(UUID monsterId, String nickname, int bond, OffsetDateTime obtainedAt,
			SpeciesDtos.SpeciesView species) {
		public static MonsterView from(OwnedMonster monster) {
			return new MonsterView(monster.getId(), monster.getNickname(), monster.getBond(), monster.getObtainedAt(),
					SpeciesDtos.SpeciesView.from(monster.getSpecies()));
		}
	}
}
