package it.unipi.monstertamers.collectionservice.persistence;

import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "team", schema = "collection_service")
public class Team {

	@Id
	private UUID id;

	@Column(name = "player_id", nullable = false)
	private UUID playerId;

	@Column(nullable = false)
	private String name;

	@Column(name = "created_at", nullable = false)
	private OffsetDateTime createdAt;

	@Column(name = "updated_at", nullable = false)
	private OffsetDateTime updatedAt;

	protected Team() {
	}

	public Team(UUID id, UUID playerId, String name, OffsetDateTime createdAt, OffsetDateTime updatedAt) {
		this.id = id;
		this.playerId = playerId;
		this.name = name;
		this.createdAt = createdAt;
		this.updatedAt = updatedAt;
	}

	public UUID getId() {
		return id;
	}

	public UUID getPlayerId() {
		return playerId;
	}

	public String getName() {
		return name;
	}

	public void rename(String name, OffsetDateTime updatedAt) {
		this.name = name;
		this.updatedAt = updatedAt;
	}

	public OffsetDateTime getCreatedAt() {
		return createdAt;
	}

	public OffsetDateTime getUpdatedAt() {
		return updatedAt;
	}

}
