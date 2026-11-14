package it.unipi.monstertamers.collectionservice.collection;

import java.text.Normalizer;

final class NicknamePolicy {
	private static final int MAX_CODE_POINTS = 80;

	private NicknamePolicy() { }

	static String sanitize(String nickname) {
		if (nickname == null) return null;
		String normalized = Normalizer.normalize(nickname, Normalizer.Form.NFC).strip();
		int codePoints = normalized.codePointCount(0, normalized.length());
		if (normalized.isEmpty() || codePoints > MAX_CODE_POINTS
				|| normalized.codePoints().anyMatch(Character::isISOControl)) {
			throw new IllegalArgumentException("Nickname must contain 1 to 80 printable characters");
		}
		return normalized;
	}
}
