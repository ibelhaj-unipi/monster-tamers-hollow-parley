package it.unipi.monstertamers.collectionservice.collection;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import it.unipi.monstertamers.collectionservice.persistence.OwnedMonster;
import it.unipi.monstertamers.collectionservice.persistence.Species;

public final class CollectionDtos {
	private CollectionDtos() { }

	public record SpeciesView(UUID id, String name, String description, String image, int force, int cunning, int empathy, String rarity) {
		public static SpeciesView from(Species s) { return new SpeciesView(s.getId(), s.getName(), s.getDescription(), "/api/v1/species/" + s.getId() + "/image", s.getForce(), s.getCunning(), s.getEmpathy(), s.getRarity() == null ? null : s.getRarity().name()); }
	}
	public record MonsterView(UUID id, SpeciesView species, String nickname, int bond, OffsetDateTime obtainedAt) {
		static MonsterView from(OwnedMonster m) { return new MonsterView(m.getId(), SpeciesView.from(m.getSpecies()), m.getNickname(), m.getBond(), m.getObtainedAt()); }
	}
	public record TeamRequest(@NotBlank @Size(max = 80) String name, @NotEmpty List<UUID> monsterIds) { }
	public record TeamView(UUID id, String name, List<MonsterView> monsters) { }
	public record GrantRequest(java.util.UUID speciesId, @NotBlank @Size(max = 160) String sourceReference) { }
}
