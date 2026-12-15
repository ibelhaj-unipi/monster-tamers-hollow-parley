package it.unipi.monstertamers.encounterservice;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Map;
import java.util.TreeMap;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** Shared tools.jackson mapper, canonical JSON for digests and SHA-256 helpers. */
public final class Json {

	public static final JsonMapper MAPPER = JsonMapper.builder().build();

	private Json() {
	}

	public static ObjectNode object() {
		return MAPPER.createObjectNode();
	}

	public static JsonNode tree(Object value) {
		return MAPPER.valueToTree(value);
	}

	public static String write(JsonNode node) {
		return MAPPER.writeValueAsString(node);
	}

	/** Object keys sorted lexicographically, arrays in order, no insignificant whitespace. */
	public static String canonical(JsonNode node) {
		StringBuilder out = new StringBuilder();
		appendCanonical(node, out);
		return out.toString();
	}

	private static void appendCanonical(JsonNode node, StringBuilder out) {
		if (node.isObject()) {
			Map<String, JsonNode> sorted = new TreeMap<>();
			for (Map.Entry<String, JsonNode> property : node.properties()) {
				sorted.put(property.getKey(), property.getValue());
			}
			out.append('{');
			boolean first = true;
			for (Map.Entry<String, JsonNode> property : sorted.entrySet()) {
				if (!first) {
					out.append(',');
				}
				first = false;
				out.append(MAPPER.writeValueAsString(property.getKey())).append(':');
				appendCanonical(property.getValue(), out);
			}
			out.append('}');
		}
		else if (node.isArray()) {
			out.append('[');
			boolean first = true;
			for (JsonNode element : node) {
				if (!first) {
					out.append(',');
				}
				first = false;
				appendCanonical(element, out);
			}
			out.append(']');
		}
		else {
			out.append(MAPPER.writeValueAsString(node));
		}
	}

	public static String sha256(String text) {
		try {
			return java.util.HexFormat.of()
				.formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
		}
		catch (NoSuchAlgorithmException impossible) {
			throw new IllegalStateException("SHA-256 is unavailable", impossible);
		}
	}

}
