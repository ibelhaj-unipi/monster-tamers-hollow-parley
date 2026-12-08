package it.unipi.monstertamers.encounterservice.client;

import java.util.UUID;

import tools.jackson.databind.JsonNode;

/** Strict field extraction from remote JSON; malformed answers are technical failures, never gameplay results. */
final class Wire {

	private Wire() {
	}

	static JsonNode object(JsonNode node) {
		if (node == null || !node.isObject()) {
			throw RemoteCallException.unavailable();
		}
		return node;
	}

	static String text(JsonNode node, String field) {
		JsonNode value = node.path(field);
		if (!value.isString() || value.stringValue().isBlank() || value.stringValue().length() > 512) {
			throw RemoteCallException.unavailable();
		}
		return value.stringValue();
	}

	static String optionalText(JsonNode node, String field) {
		JsonNode value = node.path(field);
		if (value.isMissingNode() || value.isNull()) {
			return null;
		}
		return text(node, field);
	}

	static UUID uuid(JsonNode node, String field) {
		try {
			return UUID.fromString(text(node, field));
		}
		catch (IllegalArgumentException error) {
			throw RemoteCallException.unavailable();
		}
	}

	static int integer(JsonNode node, String field) {
		JsonNode value = node.path(field);
		if (!value.isIntegralNumber() || !value.canConvertToInt()) {
			throw RemoteCallException.unavailable();
		}
		return value.intValue();
	}

	static Integer optionalInteger(JsonNode node, String field) {
		JsonNode value = node.path(field);
		if (value.isMissingNode() || value.isNull()) {
			return null;
		}
		return integer(node, field);
	}

	/** Decimal strings are canonical on the wire; a plain integer is tolerated and normalized. */
	static String decimal(JsonNode node, String field) {
		JsonNode value = node.path(field);
		String text = value.isString() ? value.stringValue()
				: value.isIntegralNumber() ? value.asString() : null;
		if (text == null || !text.matches("0|[1-9][0-9]{0,127}")) {
			throw RemoteCallException.unavailable();
		}
		return text;
	}

}
