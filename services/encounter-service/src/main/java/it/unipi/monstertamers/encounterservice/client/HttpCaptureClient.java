package it.unipi.monstertamers.encounterservice.client;

import java.util.UUID;

import org.springframework.stereotype.Component;

import it.unipi.monstertamers.encounterservice.EncounterProperties;
import it.unipi.monstertamers.encounterservice.Json;
import tools.jackson.databind.JsonNode;

/** Client for Collection's ordered capture settlement and receipt recovery. */
@Component
public class HttpCaptureClient implements CapturePort {

	private final RemoteHttp http;
	private final ServiceCredentials credentials;

	public HttpCaptureClient(EncounterProperties properties, ServiceCredentials credentials) {
		this.http = RemoteHttp.create(properties.collection());
		this.credentials = credentials;
	}

	@Override
	public CollectionReceipt put(CaptureCommand command) {
		String token = credentials.bearer(ServiceCredentials.COLLECTION, command.playerId());
		RemoteHttp.Response response = http.send("PUT", "/internal/v1/encounter-captures/" + command.encounterId(),
				"Bearer " + token, null, Json.tree(command));
		if (response.status() != 200 && response.status() != 201) {
			throw RemoteHttp.failure(response);
		}
		return parse(Wire.object(response.body()));
	}

	@Override
	public CollectionReceipt get(UUID encounterId, UUID playerId) {
		String token = credentials.bearer(ServiceCredentials.COLLECTION, playerId);
		RemoteHttp.Response response = http.send("GET", "/internal/v1/encounter-captures/" + encounterId,
				"Bearer " + token, null, null);
		if (response.status() != 200) {
			throw RemoteHttp.failure(response);
		}
		return parse(Wire.object(response.body()));
	}

	static CollectionReceipt parse(JsonNode body) {
		JsonNode bonus = Wire.object(body.path("bonusEntitlement"));
		return new CollectionReceipt(Wire.uuid(body, "receiptId"), Wire.uuid(body, "playerId"),
				Wire.uuid(body, "encounterId"), Wire.decimal(body, "resultSeq"), Wire.text(body, "resultDigest"),
				Wire.text(body, "rulesVersion"), Wire.text(body, "policyDigest"), Wire.text(body, "outcome"),
				Wire.integer(body, "tier"), Wire.uuid(body, "speciesId"), Wire.text(body, "decision"),
				Wire.optionalInteger(body, "bondBefore"), Wire.optionalInteger(body, "bondAfter"),
				new CollectionReceipt.BonusEntitlement(Wire.uuid(bonus, "entitlementId"), Wire.text(bonus, "kind"),
						Wire.decimal(bonus, "standingAmount")),
				Wire.text(body, "collectionVersion"), Wire.text(body, "committedAt"));
	}

}
