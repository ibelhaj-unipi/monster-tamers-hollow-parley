package it.unipi.monstertamers.encounterservice.client;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;

import it.unipi.monstertamers.encounterservice.EncounterProperties;
import it.unipi.monstertamers.encounterservice.Json;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;

/** Minimal JSON-over-HTTPS transport shared by the Collection and Player clients. */
final class RemoteHttp {

	private static final int MAX_BODY_BYTES = 262_144;

	record Response(int status, JsonNode body) {
	}

	private final URI origin;
	private final HttpClient client;

	private RemoteHttp(URI origin, HttpClient client) {
		this.origin = origin;
		this.client = client;
	}

	/** A transport for an unconfigured remote; every call fails as a retryable technical error. */
	static RemoteHttp create(EncounterProperties.Remote remote) {
		if (remote == null || remote.origin() == null || remote.origin().isBlank()) {
			return new RemoteHttp(null, null);
		}
		URI origin = URI.create(remote.origin().trim());
		boolean loopback = "localhost".equals(origin.getHost()) || "127.0.0.1".equals(origin.getHost());
		boolean secure = "https".equals(origin.getScheme());
		if (origin.getHost() == null || origin.getUserInfo() != null || origin.getQuery() != null
				|| origin.getFragment() != null || !(origin.getPath() == null || origin.getPath().isEmpty()
						|| origin.getPath().equals("/")) || !(secure || ("http".equals(origin.getScheme()) && loopback))) {
			throw new IllegalArgumentException("Remote origins must be https://host[:port] (http only on loopback)");
		}
		HttpClient client = remote.certificate() != null && !remote.certificate().isBlank()
				? PinnedTls.create(Path.of(remote.certificate()))
				: HttpClient.newBuilder()
					.connectTimeout(Duration.ofSeconds(5))
					.followRedirects(HttpClient.Redirect.NEVER)
					.build();
		return new RemoteHttp(origin, client);
	}

	Response send(String method, String path, String authorization, String idempotencyKey, JsonNode body) {
		if (client == null) {
			throw RemoteCallException.unavailable();
		}
		try {
			HttpRequest.Builder request = HttpRequest.newBuilder(origin.resolve(path))
				.timeout(Duration.ofSeconds(10))
				.header("Accept", "application/json");
			if (authorization != null) {
				request.header("Authorization", authorization);
			}
			if (idempotencyKey != null) {
				request.header("Idempotency-Key", idempotencyKey);
			}
			if (body == null) {
				request.method(method, HttpRequest.BodyPublishers.noBody());
			}
			else {
				request.header("Content-Type", "application/json")
					.method(method, HttpRequest.BodyPublishers.ofString(Json.write(body), StandardCharsets.UTF_8));
			}
			HttpResponse<byte[]> response = client.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
			byte[] bytes = response.body();
			if (bytes.length > MAX_BODY_BYTES) {
				throw RemoteCallException.unavailable();
			}
			JsonNode parsed = null;
			if (bytes.length > 0) {
				try {
					parsed = Json.MAPPER.readTree(bytes);
				}
				catch (JacksonException error) {
					if (response.statusCode() / 100 == 2) {
						throw RemoteCallException.unavailable();
					}
				}
			}
			return new Response(response.statusCode(), parsed);
		}
		catch (InterruptedException error) {
			Thread.currentThread().interrupt();
			throw RemoteCallException.unavailable();
		}
		catch (IOException | IllegalArgumentException error) {
			throw RemoteCallException.unavailable();
		}
	}

	/** Translates a non-success answer into a RemoteCallException carrying the remote error code. */
	static RemoteCallException failure(Response response) {
		String code = null;
		boolean retryable = false;
		JsonNode body = response.body();
		if (body != null && body.isObject()) {
			if (body.path("code").isString()) {
				code = body.path("code").stringValue();
			}
			if (body.path("retryable").isBoolean()) {
				retryable = body.path("retryable").booleanValue();
			}
		}
		int status = response.status();
		if (status == 408 || status == 429 || status >= 500) {
			retryable = true;
		}
		if (code == null || code.isBlank() || code.length() > 64) {
			code = status >= 500 ? "DEPENDENCY_UNAVAILABLE" : "REMOTE_REJECTED";
		}
		return new RemoteCallException(status, code, retryable);
	}

}
