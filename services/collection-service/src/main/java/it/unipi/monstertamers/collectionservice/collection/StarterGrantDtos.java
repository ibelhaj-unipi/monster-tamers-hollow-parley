package it.unipi.monstertamers.collectionservice.collection;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import it.unipi.monstertamers.collectionservice.persistence.StarterGrantReceipt;

public final class StarterGrantDtos {
	private StarterGrantDtos() { }

	public record StarterRequest(UUID grantId, String rulesVersion, String starterPolicyDigest) { }
	public record Starter(String species, int initialBond) { }
	public record Receipt(UUID receiptId, UUID playerId, UUID grantId, String rulesVersion,
			String starterPolicyDigest, List<Starter> starters, String collectionVersion, OffsetDateTime committedAt) {
		public static Receipt from(StarterGrantReceipt receipt) {
			return new Receipt(receipt.getReceiptId(), receipt.getPlayerId(), receipt.getGrantId(), receipt.getRulesVersion(),
				receipt.getStarterPolicyDigest(), List.of(new Starter(receipt.getStarterSpeciesOne(), 1),
						new Starter(receipt.getStarterSpeciesTwo(), 1), new Starter(receipt.getStarterSpeciesThree(), 1)),
				receipt.getCollectionVersion().toString(), receipt.getCommittedAt());
		}
	}
}
