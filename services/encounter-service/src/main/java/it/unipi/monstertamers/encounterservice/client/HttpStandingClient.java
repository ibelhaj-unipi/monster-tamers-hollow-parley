package it.unipi.monstertamers.encounterservice.client;

import java.util.UUID;

import org.springframework.stereotype.Component;

import it.unipi.monstertamers.encounterservice.EncounterProperties;
import it.unipi.monstertamers.encounterservice.Json;
import tools.jackson.databind.JsonNode;

/** Client for Player's PUT/GET /internal/v1/encounter-standing/{encounterId}. */
@Component
public class HttpStandingClient implements StandingPort {

	private final RemoteHttp http;
	private final ServiceCredentials credentials;

	public HttpStandingClient(EncounterProperties properties, ServiceCredentials credentials) {
		this.http = RemoteHttp.create(properties.player());
		this.credentials = credentials;
	}

	@Override
	public StandingReceipt put(StandingCommand command) {
		String token = credentials.bearer(ServiceCredentials.PLAYER, command.playerId());
		RemoteHttp.Response response = http.send("PUT", "/internal/v1/encounter-standing/" + command.encounterId(),
				"Bearer " + token, null, Json.tree(command));
		if (response.status() != 200 && response.status() != 201) {
			throw RemoteHttp.failure(response);
		}
		return parse(Wire.object(response.body()));
	}

	@Override
	public StandingReceipt get(UUID encounterId, UUID playerId) {
		String token = credentials.bearer(ServiceCredentials.PLAYER, playerId);
		RemoteHttp.Response response = http.send("GET", "/internal/v1/encounter-standing/" + encounterId,
				"Bearer " + token, null, null);
		if (response.status() != 200) {
			throw RemoteHttp.failure(response);
		}
		return parse(Wire.object(response.body()));
	}

	static StandingReceipt parse(JsonNode body) {
		return new StandingReceipt(Wire.uuid(body, "receiptId"), Wire.uuid(body, "playerId"),
				Wire.uuid(body, "encounterId"), Wire.decimal(body, "resultSeq"), Wire.text(body, "resultDigest"),
				Wire.uuid(body, "collectionReceiptId"), Wire.text(body, "collectionReceiptDigest"),
				Wire.uuid(body, "entitlementId"), Wire.decimal(body, "baseStanding"),
				Wire.decimal(body, "bonusStanding"), Wire.decimal(body, "totalStanding"),
				Wire.decimal(body, "standingBefore"), Wire.decimal(body, "standingAfter"),
				Wire.integer(body, "rankAfter"), Wire.uuid(body, "progressionVersion"),
				Wire.text(body, "committedAt"));
	}

}
