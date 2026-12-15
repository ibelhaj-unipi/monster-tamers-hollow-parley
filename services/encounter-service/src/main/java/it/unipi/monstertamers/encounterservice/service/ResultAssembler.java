package it.unipi.monstertamers.encounterservice.service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Component;

import it.unipi.monstertamers.encounterservice.EncounterProperties;
import it.unipi.monstertamers.encounterservice.Json;
import it.unipi.monstertamers.encounterservice.client.PlayerSnapshot;
import it.unipi.monstertamers.encounterservice.client.TeamSnapshot;
import it.unipi.monstertamers.encounterservice.persistence.Sighting;
import it.unipi.monstertamers.encounterservice.rules.Negotiation;
import it.unipi.monstertamers.encounterservice.rules.NegotiationRules;
import it.unipi.monstertamers.encounterservice.rules.Species;
import it.unipi.monstertamers.encounterservice.rules.SpeciesCatalog;
import it.unipi.monstertamers.encounterservice.rules.TeamMember;
import tools.jackson.databind.node.ObjectNode;

/**
 * Validates frozen snapshots against the catalogue, runs the pure rules with the stored jitters, and builds the
 * immutable fact set whose canonical SHA-256 is the resultDigest. The hidden jitters live only in these facts.
 */
@Component
public class ResultAssembler {

	/** Thrown when a snapshot contradicts the approved content or request; maps to a technical rejection. */
	static final class SnapshotMismatchException extends RuntimeException {

		private static final long serialVersionUID = 1L;

		SnapshotMismatchException(String message) {
			super(message);
		}

	}

	public record Assembled(Negotiation negotiation, ObjectNode facts, String resultDigest, Species wild) {
	}

	private final EncounterProperties properties;

	public ResultAssembler(EncounterProperties properties) {
		this.properties = properties;
	}

	public Assembled assemble(UUID playerId, UUID encounterId, Sighting sighting, TeamSnapshot team,
			PlayerSnapshot player) {
		verify(playerId, encounterId, sighting, team, player);
		Species wild = SpeciesCatalog.find(sighting.speciesId())
			.orElseThrow(() -> new SnapshotMismatchException("Unknown wild species"));
		List<TeamMember> members = new ArrayList<>();
		for (TeamSnapshot.Member member : team.members()) {
			Species catalogue = SpeciesCatalog.find(member.speciesId())
				.orElseThrow(() -> new SnapshotMismatchException("Unknown team species"));
			if (!catalogue.base().equals(member.baseAttributes()) || catalogue.habitat() != member.habitat()
					|| catalogue.trait() != member.trait() || catalogue.rarity() != member.rarity()) {
				throw new SnapshotMismatchException("Team member does not match the approved catalogue");
			}
			members.add(new TeamMember(member.speciesId(), member.baseAttributes(), member.habitat(), member.trait(),
					member.bond()));
		}
		Negotiation negotiation = NegotiationRules.resolve(members, player.charter(), wild, sighting.tier(),
				sighting.jitter());

		ObjectNode facts = Json.object();
		facts.put("playerId", playerId.toString());
		facts.put("encounterId", encounterId.toString());
		facts.put("rulesVersion", properties.rulesVersion());
		facts.put("contentVersion", properties.contentVersion());
		facts.put("policyDigest", properties.policyDigest());
		ObjectNode sightingSnapshot = facts.putObject("sightingSnapshot");
		sightingSnapshot.put("sightingId", sighting.sightingId().toString());
		sightingSnapshot.put("sightingVersion", sighting.sightingVersion());
		sightingSnapshot.put("speciesId", wild.id().toString());
		sightingSnapshot.put("speciesName", wild.name());
		sightingSnapshot.put("rarity", sighting.rarity().name());
		sightingSnapshot.put("tier", sighting.tier());
		sightingSnapshot.put("rulesVersion", sighting.rulesVersion());
		sightingSnapshot.put("contentVersion", sighting.contentVersion());
		sightingSnapshot.set("jitter", Json.tree(sighting.jitter()));
		facts.set("teamSnapshot", Json.tree(team));
		facts.set("playerSnapshot", Json.tree(player));
		facts.set("calculationTrace", Json.tree(negotiation));
		facts.set("rawMet", Json.tree(negotiation.rawMet()));
		facts.set("met", Json.tree(negotiation.met()));
		facts.put("outcome", negotiation.outcome().name());
		String digest = Json.sha256(Json.canonical(facts));
		return new Assembled(negotiation, facts, digest, wild);
	}

	private void verify(UUID playerId, UUID encounterId, Sighting sighting, TeamSnapshot team, PlayerSnapshot player) {
		String rules = properties.rulesVersion();
		if (!playerId.equals(team.playerId()) || !encounterId.equals(team.encounterId())
				|| !rules.equals(team.rulesVersion()) || team.members().isEmpty()
				|| team.members().size() > NegotiationRules.MAX_TEAM_SIZE
				|| !properties.contentVersion().equals(team.contentVersion())) {
			throw new SnapshotMismatchException("Team snapshot does not match the admission");
		}
		if (!playerId.equals(player.playerId()) || !encounterId.equals(player.encounterId())
				|| !rules.equals(player.rulesVersion()) || player.tier() != sighting.tier()
				|| player.charter() == null) {
			throw new SnapshotMismatchException("Player snapshot does not match the admission");
		}
	}

}
