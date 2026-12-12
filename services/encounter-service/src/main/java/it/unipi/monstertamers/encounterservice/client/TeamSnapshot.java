package it.unipi.monstertamers.encounterservice.client;

import java.util.List;
import java.util.UUID;

import it.unipi.monstertamers.encounterservice.rules.Habitat;
import it.unipi.monstertamers.encounterservice.rules.Rarity;
import it.unipi.monstertamers.encounterservice.rules.Stats;
import it.unipi.monstertamers.encounterservice.rules.Trait;

/** Frozen committed Collection state (rules section 8.2). Members are ordered; the first is the Lead. */
public record TeamSnapshot(UUID snapshotId, UUID encounterId, UUID playerId, String teamVersion, String rulesVersion,
		String contentVersion, String collectionAppliedResultSeq, List<Member> members) {

	public TeamSnapshot {
		members = members == null ? List.of() : List.copyOf(members);
	}

	public record Member(UUID speciesId, String speciesVersion, Stats baseAttributes, int bond, Habitat habitat,
			Trait trait, Rarity rarity, String entryVersion) {
	}

}
