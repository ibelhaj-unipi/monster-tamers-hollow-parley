package it.unipi.monstertamers.encounterservice.rules;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** The ten predefined species of rules section 3.1. Species ids match Collection's seeded catalogue. */
public final class SpeciesCatalog {

	public static final Species MOSSGRUM = species(1, "Mossgrum", Habitat.MARSH, 6, 2, 4, Trait.STEADFAST, Rarity.COMMON);
	public static final Species QUILLWICK = species(2, "Quillwick", Habitat.CANOPY, 2, 6, 4, Trait.MIRROR, Rarity.COMMON);
	public static final Species GLIMMOTH = species(3, "Glimmoth", Habitat.CAVERN, 2, 4, 7, Trait.SWAY_FORCE, Rarity.COMMON);
	public static final Species DUNEKIT = species(4, "Dunekit", Habitat.DUNES, 5, 5, 3, Trait.PACK, Rarity.COMMON);
	public static final Species CRAGMAW = species(5, "Cragmaw", Habitat.CLIFF, 8, 3, 2, Trait.KEYSTONE, Rarity.UNCOMMON);
	public static final Species THRUMLARK = species(6, "Thrumlark", Habitat.CLIFF, 3, 7, 5, Trait.SWAY_EMPATHY, Rarity.UNCOMMON);
	public static final Species BOGWHISPER = species(7, "Bogwhisper", Habitat.MARSH, 2, 5, 8, Trait.PACK, Rarity.UNCOMMON);
	public static final Species VEILFANG = species(8, "Veilfang", Habitat.CANOPY, 7, 6, 3, Trait.SWAY_CUNNING, Rarity.RARE);
	public static final Species HOLLOWSTAG = species(9, "Hollowstag", Habitat.CAVERN, 6, 4, 8, Trait.KEYSTONE, Rarity.RARE);
	public static final Species SALTWYRM = species(10, "Saltwyrm", Habitat.DUNES, 9, 5, 4, Trait.STEADFAST, Rarity.RARE);

	private static final List<Species> ALL = List.of(MOSSGRUM, QUILLWICK, GLIMMOTH, DUNEKIT, CRAGMAW, THRUMLARK,
			BOGWHISPER, VEILFANG, HOLLOWSTAG, SALTWYRM);
	private static final Map<UUID, Species> BY_ID = ALL.stream()
			.collect(Collectors.toUnmodifiableMap(Species::id, Function.identity()));
	private static final Map<String, Species> BY_NAME = ALL.stream()
			.collect(Collectors.toUnmodifiableMap(Species::name, Function.identity()));

	private SpeciesCatalog() {
	}

	private static Species species(int ordinal, String name, Habitat habitat, int force, int cunning, int empathy,
			Trait trait, Rarity rarity) {
		UUID id = new UUID(0x1000000000004000L, 0x8000000000000000L | ordinal);
		return new Species(id, name, habitat, new Stats(force, cunning, empathy), trait, rarity);
	}

	public static List<Species> all() {
		return ALL;
	}

	public static Optional<Species> find(UUID id) {
		return Optional.ofNullable(BY_ID.get(id));
	}

	public static Optional<Species> findByName(String name) {
		return Optional.ofNullable(BY_NAME.get(name));
	}

	public static Species require(UUID id) {
		return find(id).orElseThrow(() -> new IllegalArgumentException("Unknown species " + id));
	}

	public static List<Species> ofRarity(Rarity rarity) {
		return ALL.stream().filter(species -> species.rarity() == rarity).toList();
	}

}
