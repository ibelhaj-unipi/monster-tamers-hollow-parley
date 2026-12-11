package it.unipi.monstertamers.encounterservice.client;

import org.springframework.stereotype.Component;

import it.unipi.monstertamers.encounterservice.EncounterProperties;
import it.unipi.monstertamers.encounterservice.Json;
import it.unipi.monstertamers.encounterservice.rules.Charter;
import tools.jackson.databind.JsonNode;

/** Client for Player's proposed POST /internal/v1/player-snapshots (not implemented upstream yet). */
@Component
public class HttpPlayerSnapshotClient implements PlayerSnapshotPort {

	private final RemoteHttp http;
	private final ServiceCredentials credentials;

	public HttpPlayerSnapshotClient(EncounterProperties properties, ServiceCredentials credentials) {
		this.http = RemoteHttp.create(properties.player());
		this.credentials = credentials;
	}

	@Override
	public PlayerSnapshot snapshot(PlayerSnapshotRequest request) {
		String token = credentials.bearer(ServiceCredentials.PLAYER, request.playerId());
		RemoteHttp.Response response = http.send("POST", "/internal/v1/player-snapshots", "Bearer " + token,
				"player-snapshot:" + request.encounterId(), Json.tree(request));
		if (response.status() != 200 && response.status() != 201) {
			throw RemoteHttp.failure(response);
		}
		return parse(Wire.object(response.body()));
	}

	static PlayerSnapshot parse(JsonNode body) {
		try {
			return new PlayerSnapshot(Wire.uuid(body, "snapshotId"), Wire.uuid(body, "encounterId"),
					Wire.uuid(body, "playerId"), Wire.integer(body, "tier"),
					Charter.valueOf(Wire.text(body, "charter")), Wire.text(body, "charterVersion"),
					Wire.decimal(body, "standing"), Wire.integer(body, "rank"), Wire.text(body, "progressionVersion"),
					Wire.decimal(body, "playerAppliedResultSeq"), Wire.text(body, "rulesVersion"));
		}
		catch (IllegalArgumentException error) {
			throw RemoteCallException.unavailable();
		}
	}

}
