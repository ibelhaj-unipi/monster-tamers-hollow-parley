package it.unipi.monstertamers.collectionservice.persistence;

import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "starter_grant_receipt", schema = "collection_service")
public class StarterGrantReceipt {
	@Id
	@Column(name = "receipt_id", nullable = false)
	private UUID receiptId;

	@Column(name = "player_id", nullable = false, unique = true)
	private UUID playerId;

	@Column(name = "grant_id", nullable = false, unique = true)
	private UUID grantId;

	@Column(name = "rules_version", nullable = false)
	private String rulesVersion;

	@Column(name = "starter_policy_digest", nullable = false)
	private String starterPolicyDigest;

	@Column(name = "starter_species_one", nullable = false)
	private String starterSpeciesOne;

	@Column(name = "starter_species_two", nullable = false)
	private String starterSpeciesTwo;

	@Column(name = "starter_species_three", nullable = false)
	private String starterSpeciesThree;

	@Column(name = "collection_version", nullable = false)
	private UUID collectionVersion;

	@Column(name = "committed_at", nullable = false)
	private OffsetDateTime committedAt;

	protected StarterGrantReceipt() { }

	public StarterGrantReceipt(UUID receiptId, UUID playerId, UUID grantId, String rulesVersion,
			String starterPolicyDigest, UUID collectionVersion, OffsetDateTime committedAt) {
		this.receiptId = receiptId;
		this.playerId = playerId;
		this.grantId = grantId;
		this.rulesVersion = rulesVersion;
		this.starterPolicyDigest = starterPolicyDigest;
		this.starterSpeciesOne = "Mossgrum";
		this.starterSpeciesTwo = "Quillwick";
		this.starterSpeciesThree = "Glimmoth";
		this.collectionVersion = collectionVersion;
		this.committedAt = committedAt;
	}

	public UUID getReceiptId() { return receiptId; }
	public UUID getPlayerId() { return playerId; }
	public UUID getGrantId() { return grantId; }
	public String getRulesVersion() { return rulesVersion; }
	public String getStarterPolicyDigest() { return starterPolicyDigest; }
	public String getStarterSpeciesOne() { return starterSpeciesOne; }
	public String getStarterSpeciesTwo() { return starterSpeciesTwo; }
	public String getStarterSpeciesThree() { return starterSpeciesThree; }
	public UUID getCollectionVersion() { return collectionVersion; }
	public OffsetDateTime getCommittedAt() { return committedAt; }
}
