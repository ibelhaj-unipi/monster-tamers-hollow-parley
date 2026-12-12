package it.unipi.monstertamers.encounterservice.service;

import java.util.regex.Pattern;

final class Keys {

	private static final Pattern IDEMPOTENCY_KEY = Pattern.compile("[A-Za-z0-9._:-]{1,128}");

	private Keys() {
	}

	static boolean valid(String key) {
		return key != null && IDEMPOTENCY_KEY.matcher(key).matches();
	}

}
