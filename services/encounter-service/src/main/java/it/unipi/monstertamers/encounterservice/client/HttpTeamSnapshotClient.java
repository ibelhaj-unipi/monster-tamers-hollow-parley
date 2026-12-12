package it.unipi.monstertamers.encounterservice.client;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import it.unipi.monstertamers.encounterservice.EncounterProperties;
import it.unipi.monstertamers.encounterservice.Json;
import it.unipi.monstertamers.encounterservice.rules.Habitat;
import it.unipi.monstertamers.encounterservice.rules.Rarity;
import it.unipi.monstertamers.encounterservice.rules.Stats;
import it.unipi.monstertamers.encounterservice.rules.Trait;
import tools.jackson.databind.JsonNode;

/** Reads the immutable admission snapshot for the selected saved team. */
@Component
public class HttpTeamSnapshotClient implements TeamSnapshotPort {

	private final RemoteHttp http;
	private final ServiceCredentials credentials;

	public HttpTeamSnapshotClient(EncounterProperties properties, ServiceCredentials credentials) {
		this.http = RemoteHttp.create(properties.collection());
		this.credentials = credentials;
	}

	@Override
	public TeamSnapshot snapshot(TeamSnapshotRequest request) {
		String token = credentials.bearer(ServiceCredentials.COLLECTION, request.playerId());
		RemoteHttp.Response response = http.send("POST", "/internal/v1/team-snapshots", "Bearer " + token,
				"team-snapshot:" + request.encounterId(), Json.tree(request));
		if (response.status() == 404) {
			throw new RemoteCallException(409, "TEAM_INVALID", false);
		}
		if (response.status() != 200 && response.status() != 201) {
			throw RemoteHttp.failure(response);
		}
		JsonNode body = Wire.object(response.body());
		if (!request.teamId().equals(Wire.uuid(body, "teamId"))
				|| !request.expectedTeamVersion().equals(Wire.text(body, "teamVersion"))) {
			throw RemoteCallException.unavailable();
		}
		return parse(body);
	}

	static TeamSnapshot parse(JsonNode body) {
		JsonNode members = body.path("members");
		if (!members.isArray()) {
			throw RemoteCallException.unavailable();
		}
		List<TeamSnapshot.Member> parsed = new ArrayList<>();
		for (JsonNode member : members) {
			JsonNode stats = Wire.object(member.path("baseAttributes"));
			try {
				parsed.add(new TeamSnapshot.Member(Wire.uuid(member, "speciesId"), Wire.text(member, "speciesVersion"),
						new Stats(Wire.integer(stats, "force"), Wire.integer(stats, "cunning"),
								Wire.integer(stats, "empathy")),
						Wire.integer(member, "bond"), Habitat.valueOf(Wire.text(member, "habitat")),
						Trait.valueOf(Wire.text(member, "trait")), Rarity.valueOf(Wire.text(member, "rarity")),
						Wire.text(member, "entryVersion")));
			}
			catch (IllegalArgumentException error) {
				throw RemoteCallException.unavailable();
			}
		}
		return new TeamSnapshot(Wire.uuid(body, "snapshotId"), Wire.uuid(body, "encounterId"),
				Wire.uuid(body, "playerId"), Wire.text(body, "teamVersion"), Wire.text(body, "rulesVersion"),
				Wire.text(body, "contentVersion"), Wire.decimal(body, "collectionAppliedResultSeq"), parsed);
	}

}
