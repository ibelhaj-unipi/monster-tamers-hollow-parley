package it.unipi.monstertamers.collectionservice.persistence;

import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(name = "owned_monster", schema = "collection_service")
public class OwnedMonster {

	@Id
	private UUID id;

	@Column(name = "player_id", nullable = false)
	private UUID playerId;

	@ManyToOne(optional = false, fetch = FetchType.LAZY)
	@JoinColumn(name = "species_id", nullable = false)
	private Species species;

	private String nickname;

	@Column(nullable = false)
	private int bond;

	@Version
	@Column(name = "entry_version", nullable = false)
	private long entryVersion;

	@Column(name = "obtained_at", nullable = false)
	private OffsetDateTime obtainedAt;

	@Enumerated(EnumType.STRING)
	@Column(name = "obtained_source", nullable = false)
	private ObtainedSource obtainedSource;

	@Column(name = "source_reference")
	private String sourceReference;

	protected OwnedMonster() {
	}

	public OwnedMonster(UUID id, UUID playerId, Species species, String nickname, int bond,
			OffsetDateTime obtainedAt, ObtainedSource obtainedSource, String sourceReference) {
		this.id = id;
		this.playerId = playerId;
		this.species = species;
		this.nickname = nickname;
		this.bond = bond;
		this.obtainedAt = obtainedAt;
		this.obtainedSource = obtainedSource;
		this.sourceReference = sourceReference;
	}

	public UUID getId() {
		return id;
	}

	public UUID getPlayerId() {
		return playerId;
	}

	public Species getSpecies() {
		return species;
	}

	public String getNickname() {
		return nickname;
	}

	public void changeNickname(String nickname) {
		this.nickname = nickname;
	}

	public int getBond() {
		return bond;
	}

	public long getEntryVersion() { return entryVersion; }

	public OffsetDateTime getObtainedAt() {
		return obtainedAt;
	}

	public ObtainedSource getObtainedSource() {
		return obtainedSource;
	}

	public String getSourceReference() {
		return sourceReference;
	}

}
