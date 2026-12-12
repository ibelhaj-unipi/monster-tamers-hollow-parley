package it.unipi.monstertamers.encounterservice.service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

import it.unipi.monstertamers.encounterservice.Json;
import it.unipi.monstertamers.encounterservice.api.ApiException;
import it.unipi.monstertamers.encounterservice.persistence.EncounterRepository;
import it.unipi.monstertamers.encounterservice.persistence.StoredEncounter;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** Immutable participating-team/result history with the receipt-derived settlement projection. */
@Service
public class HistoryService {

	public static final int MAX_LIMIT = 100;

	private final EncounterRepository encounters;

	public HistoryService(EncounterRepository encounters) {
		this.encounters = encounters;
	}

	public JsonNode list(PlayerContext player, int limit, String cursor) {
		if (limit < 1 || limit > MAX_LIMIT) {
			throw ApiException.invalid();
		}
		Instant before = null;
		UUID beforeId = null;
		if (cursor != null) {
			try {
				String[] parts = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8).split("\\|");
				if (parts.length != 2) {
					throw ApiException.invalid();
				}
				before = Instant.parse(parts[0]);
				beforeId = UUID.fromString(parts[1]);
			}
			catch (IllegalArgumentException | java.time.format.DateTimeParseException error) {
				throw ApiException.invalid();
			}
		}
		List<StoredEncounter> rows = encounters.list(player.playerId(), limit, before, beforeId);
		ObjectNode page = Json.object();
		ArrayNode items = page.putArray("items");
		for (int index = 0; index < Math.min(limit, rows.size()); index++) {
			items.add(summary(rows.get(index)));
		}
		if (rows.size() > limit) {
			StoredEncounter last = rows.get(limit - 1);
			page.put("nextCursor", Base64.getUrlEncoder().withoutPadding().encodeToString(
					(last.recordedAt() + "|" + last.encounterId()).getBytes(StandardCharsets.UTF_8)));
		}
		else {
			page.putNull("nextCursor");
		}
		return page;
	}

	public JsonNode detail(PlayerContext player, UUID encounterId) {
		StoredEncounter row = encounters.find(encounterId, player.playerId()).orElseThrow(ApiException::notFound);
		ObjectNode result;
		try {
			result = (ObjectNode) Json.MAPPER.readTree(row.detailsJson());
		}
		catch (JacksonException | ClassCastException error) {
			throw ApiException.dependency();
		}
		result.put("resultSeq", Long.toString(row.resultSeq()));
		result.put("resultDigest", row.resultDigest());
		result.put("recordedAt", row.recordedAt().toString());
		result.put("effectsStatus", row.effectsStatus());
		ObjectNode settlement = result.putObject("settlement");
		settlement.put("status", row.effectsStatus());
		settlement.put("collectionReceiptId", row.collectionReceiptId());
		settlement.put("standingReceiptId", row.standingReceiptId());
		return result;
	}

	private static ObjectNode summary(StoredEncounter row) {
		ObjectNode item = Json.object();
		item.put("encounterId", row.encounterId().toString());
		item.put("resultSeq", Long.toString(row.resultSeq()));
		item.put("tier", row.tier());
		item.put("wildSpeciesId", row.wildSpeciesId().toString());
		item.put("outcome", row.outcome());
		item.put("recordedAt", row.recordedAt().toString());
		item.put("effectsStatus", row.effectsStatus());
		return item;
	}

}
