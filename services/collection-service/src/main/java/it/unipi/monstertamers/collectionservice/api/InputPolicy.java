package it.unipi.monstertamers.collectionservice.api;

import java.util.UUID;
import java.util.regex.Pattern;

public final class InputPolicy {
	private static final Pattern VERSION = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._+-]{0,255}");

	private InputPolicy() { }

	public static UUID uuid(String text) {
		UUID id = UUID.fromString(text);
		if (!id.toString().equalsIgnoreCase(text)) throw new IllegalArgumentException("Invalid UUID");
		return id;
	}

	public static boolean validVersion(String text) {
		return VERSION.matcher(text).matches();
	}

	public static boolean printable(String text) {
		return text.codePoints().noneMatch(c -> Character.isISOControl(c)
				|| Character.getType(c) == Character.SURROGATE || Character.getType(c) == Character.FORMAT
				|| Character.getType(c) == Character.LINE_SEPARATOR || Character.getType(c) == Character.PARAGRAPH_SEPARATOR);
	}
}
