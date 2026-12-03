package it.unipi.monstertamers.collectionservice.persistence;

import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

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

	@Version
	@Column(name = "team_version", nullable = false)
	private long teamVersion;

	@Column(name = "rules_version", nullable = false)
	private String rulesVersion = "v1.0";

	@Column(nullable = false)
	private boolean valid;

	@JdbcTypeCode(SqlTypes.ARRAY)
	@Column(name = "validation_codes", nullable = false, columnDefinition = "text[]")
	private String[] validationCodes = { "TEAM_EMPTY" };

	protected Team() {
	}

	public Team(UUID id, UUID playerId, String name, OffsetDateTime createdAt, OffsetDateTime updatedAt) {
		this.id = id;
		this.playerId = playerId;
		this.name = name;
		this.createdAt = createdAt;
		this.updatedAt = updatedAt;
		this.teamVersion = 0;
		this.rulesVersion = "v1.0";
		this.valid = false;
		this.validationCodes = new String[] { "TEAM_EMPTY" };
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

	public long getTeamVersion() { return teamVersion; }

	public String getRulesVersion() { return rulesVersion; }

	public boolean isValid() { return valid; }

	public String[] getValidationCodes() { return validationCodes.clone(); }

	public void saveMembers(java.util.List<OwnedMonster> members, OffsetDateTime updatedAt) {
		this.updatedAt = updatedAt;
		this.valid = !members.isEmpty();
		this.validationCodes = members.isEmpty() ? new String[] { "TEAM_EMPTY" } : new String[0];
	}

}
