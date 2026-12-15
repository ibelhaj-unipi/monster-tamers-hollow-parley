package it.unipi.monstertamers.encounterservice.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import jakarta.servlet.http.HttpServletResponse;

import it.unipi.monstertamers.encounterservice.Json;
import it.unipi.monstertamers.encounterservice.api.ApiExceptionHandler;

final class ErrorWriter {

	private ErrorWriter() {
	}

	static void write(HttpServletResponse response, int status, String code) throws IOException {
		response.setStatus(status);
		response.setContentType("application/json");
		response.getOutputStream().write(Json.tree(ApiExceptionHandler.payload(code, false)).toString()
			.getBytes(StandardCharsets.UTF_8));
	}

}
