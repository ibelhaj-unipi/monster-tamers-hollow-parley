package it.unipi.monstertamers.encounterservice.rules;

import java.util.UUID;

public record Species(UUID id, String name, Habitat habitat, Stats base, Trait trait, Rarity rarity) {
}
