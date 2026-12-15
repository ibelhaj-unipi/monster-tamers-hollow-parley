package it.unipi.monstertamers.collectionservice.collection;

import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.JsonNode;
import it.unipi.monstertamers.collectionservice.api.InputPolicy;
import tools.jackson.databind.json.JsonMapper;

@Service
public class CaptureSettlementService {
	private static final JsonMapper JSON = JsonMapper.builder().build();
	private static final Set<String> OUTCOMES = Set.of("ACCORD", "FLAWLESS_ACCORD", "TRUCE", "REBUFF");
	private final JdbcTemplate jdbc;
	private final String rules;
	private final String policy;

	public CaptureSettlementService(JdbcTemplate jdbc, @Value("${collection.encounter.rules-version}") String rules,
			@Value("${collection.encounter.policy-digest}") String policy) {
		this.jdbc = jdbc;
		this.rules = rules;
		this.policy = policy;
	}

	public record Command(UUID playerId, UUID encounterId, String resultSeq, String resultDigest,
			String rulesVersion, String policyDigest, String outcome, int tier, UUID speciesId) {
		static Command parse(UUID encounter, JsonNode body) {
			if (!body.isObject() || body.size() != 9 || !body.path("tier").isIntegralNumber()
					|| !body.path("tier").canConvertToInt()) throw invalid();
			var command = new Command(uuid(body, "playerId"), uuid(body, "encounterId"), text(body, "resultSeq"),
					text(body, "resultDigest"), text(body, "rulesVersion"), text(body, "policyDigest"),
					text(body, "outcome"), body.get("tier").intValue(), uuid(body, "speciesId"));
			if (!encounter.equals(command.encounterId()) || !InputPolicy.validVersion(command.rulesVersion())
					|| !command.resultSeq().matches("[1-9][0-9]{0,127}")
					|| !command.resultDigest().matches("[0-9a-f]{64}") || !command.policyDigest().matches("[0-9a-f]{64}")
					|| !OUTCOMES.contains(command.outcome()) || command.tier() < 1 || command.tier() > 3) throw invalid();
			return command;
		}

		private static String text(JsonNode body, String name) {
			var value = body.path(name);
			if (!value.isString() || value.stringValue().isBlank() || value.stringValue().length() > 256
					|| value.stringValue().indexOf(0) >= 0) throw invalid();
			return value.stringValue();
		}

		private static UUID uuid(JsonNode body, String name) {
			return InputPolicy.uuid(text(body, name));
		}

		private static ResponseStatusException invalid() {
			return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid capture command");
		}
	}

	@Transactional(isolation = Isolation.READ_COMMITTED)
	public JsonNode settle(Command command) {
		String response = jdbc.queryForObject("SELECT collection_service.settle_capture(CAST(? AS jsonb), ?, ?)::text",
				String.class, JSON.writeValueAsString(command), rules, policy);
		return JSON.readTree(response);
	}

	public JsonNode receipt(UUID encounterId) {
		return jdbc.query("SELECT receipt FROM collection_service.capture_receipt WHERE encounter_id = ?",
				(rs, row) -> JSON.readTree(rs.getString(1)), encounterId).stream().findFirst()
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
	}
}
