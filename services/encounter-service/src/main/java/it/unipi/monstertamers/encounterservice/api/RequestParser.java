package it.unipi.monstertamers.encounterservice.api;

import java.util.Set;
import java.util.UUID;

import it.unipi.monstertamers.encounterservice.Json;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;

/** Strict body parsing: exactly the declared fields, exact types, no scalar coercion, no unknown fields. */
final class RequestParser {

	private static final int MAX_BODY_CHARS = 4096;

	private final JsonNode body;

	private RequestParser(JsonNode body) {
		this.body = body;
	}

	static RequestParser parse(String text, Set<String> fields) {
		if (text == null || text.length() > MAX_BODY_CHARS) {
			throw ApiException.invalid();
		}
		JsonNode node;
		try {
			node = Json.MAPPER.readTree(text);
		}
		catch (JacksonException error) {
			throw ApiException.invalid();
		}
		if (node == null || !node.isObject() || node.size() != fields.size()) {
			throw ApiException.invalid();
		}
		for (String name : node.propertyNames()) {
			if (!fields.contains(name)) {
				throw ApiException.invalid();
			}
		}
		return new RequestParser(node);
	}

	int integer(String field) {
		JsonNode value = body.path(field);
		if (!value.isIntegralNumber() || !value.canConvertToInt()) {
			throw ApiException.invalid();
		}
		return value.intValue();
	}

	String string(String field) {
		JsonNode value = body.path(field);
		if (!value.isString() || value.stringValue().isBlank() || value.stringValue().length() > 256) {
			throw ApiException.invalid();
		}
		return value.stringValue();
	}

	UUID uuid(String field) {
		try {
			return UUID.fromString(string(field));
		}
		catch (IllegalArgumentException error) {
			throw ApiException.invalid();
		}
	}

}
