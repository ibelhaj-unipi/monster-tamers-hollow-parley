package it.unipi.monstertamers.encounterservice.client;

import org.springframework.stereotype.Component;

import it.unipi.monstertamers.encounterservice.EncounterProperties;
import tools.jackson.databind.JsonNode;

@Component
public class HttpPlayerDirectory implements PlayerDirectory {

	private final RemoteHttp http;

	public HttpPlayerDirectory(EncounterProperties properties) {
		this.http = RemoteHttp.create(properties.player());
	}

	@Override
	public PlayerState state(String authorizationHeader) {
		if (authorizationHeader == null || authorizationHeader.isBlank()) {
			throw new RemoteCallException(401, "UNAUTHENTICATED", false);
		}
		RemoteHttp.Response response = http.send("GET", "/api/v1/players/me/state", authorizationHeader, null, null);
		if (response.status() != 200) {
			throw RemoteHttp.failure(response);
		}
		JsonNode body = Wire.object(response.body());
		String standing = Wire.decimal(body, "standing");
		int rank = Wire.integer(body, "rank");
		return new PlayerState(Wire.uuid(body, "playerId"), standing, rank, Wire.optionalText(body, "charter"),
				Wire.optionalText(body, "onboardingStatus"), Wire.optionalText(body, "rulesVersion"));
	}

}
