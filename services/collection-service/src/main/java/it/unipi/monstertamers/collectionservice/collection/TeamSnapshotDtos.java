package it.unipi.monstertamers.collectionservice.collection;

import java.util.List;
import java.util.UUID;

import it.unipi.monstertamers.collectionservice.persistence.OwnedMonster;

public final class TeamSnapshotDtos {
	private TeamSnapshotDtos() { }

	public record CurrentSnapshot(UUID teamId, UUID playerId, long teamVersion,
			String rulesVersion, List<MemberSnapshot> members) { }

	public record TeamSnapshot(UUID encounterId, UUID teamId, UUID playerId, long teamVersion,
			String rulesVersion, List<MemberSnapshot> members) { }

	public record MemberSnapshot(int position, UUID monsterId, UUID speciesId, String speciesVersion,
			SpeciesDtos.BaseAttributes baseAttributes, int bond, String habitat, SpeciesDtos.TraitView trait,
			String rarity, long entryVersion) {
		public static MemberSnapshot from(int position, OwnedMonster monster) {
			var species = monster.getSpecies();
			return new MemberSnapshot(position, monster.getId(), species.getId(), species.getSpeciesVersion(),
					new SpeciesDtos.BaseAttributes(species.getForce(), species.getCunning(), species.getEmpathy()),
					monster.getBond(), species.getHabitat(), SpeciesDtos.TraitView.from(species.getTrait()),
					species.getRarity() == null ? null : species.getRarity().name(), monster.getEntryVersion());
		}
	}
}
