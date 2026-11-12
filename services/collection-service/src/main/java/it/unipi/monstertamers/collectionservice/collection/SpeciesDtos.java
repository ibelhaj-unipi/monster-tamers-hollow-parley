package it.unipi.monstertamers.collectionservice.collection;

import java.util.UUID;

import it.unipi.monstertamers.collectionservice.persistence.Species;

public final class SpeciesDtos {
	private SpeciesDtos() { }

	public record BaseAttributes(int force, int cunning, int empathy) { }

	public record SpeciesView(UUID speciesId, String speciesVersion, String name, String imageUrl,
			BaseAttributes baseAttributes, String habitat, TraitView trait, String rarity) {
		public static SpeciesView from(Species species) {
			return new SpeciesView(species.getId(), species.getSpeciesVersion(), species.getName(),
					"/api/v1/species/" + species.getId() + "/image", new BaseAttributes(species.getForce(), species.getCunning(), species.getEmpathy()),
					species.getHabitat(), TraitView.from(species.getTrait()), species.getRarity() == null ? null : species.getRarity().name());
		}
	}

	public record TraitView(String kind, String axis) {
		static TraitView from(String trait) {
			if (trait != null && trait.startsWith("SWAY_")) return new TraitView("SWAY", trait.substring("SWAY_".length()));
			return new TraitView(trait, null);
		}
	}
}
