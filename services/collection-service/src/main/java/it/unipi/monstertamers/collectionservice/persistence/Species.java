package it.unipi.monstertamers.collectionservice.persistence;

import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "species", schema = "collection_service")
public class Species {

	@Id
	private UUID id;

	@Column(nullable = false, unique = true)
	private String name;

	@Column(name = "species_version", nullable = false)
	private String speciesVersion;

	@Column(nullable = false)
	private String description;

	@Column(name = "image_reference", nullable = false)
	private String imageReference;

	@Column(nullable = false)
	private int force;

	@Column(nullable = false)
	private int cunning;

	@Column(nullable = false)
	private int empathy;

	@Column(nullable = false)
	private String habitat;

	@Column(nullable = false)
	private String trait;

	@Enumerated(EnumType.STRING)
	private Rarity rarity;

	@Column(name = "created_at", nullable = false, insertable = false, updatable = false)
	private OffsetDateTime createdAt;

	protected Species() {
	}

	public UUID getId() {
		return id;
	}

	public String getName() {
		return name;
	}

	public String getSpeciesVersion() { return speciesVersion; }

	public String getDescription() {
		return description;
	}

	public String getImageReference() {
		return imageReference;
	}

	public int getForce() {
		return force;
	}

	public int getCunning() {
		return cunning;
	}

	public int getEmpathy() {
		return empathy;
	}

	public String getHabitat() { return habitat; }

	public String getTrait() { return trait; }

	public Rarity getRarity() {
		return rarity;
	}

	public OffsetDateTime getCreatedAt() {
		return createdAt;
	}

}
