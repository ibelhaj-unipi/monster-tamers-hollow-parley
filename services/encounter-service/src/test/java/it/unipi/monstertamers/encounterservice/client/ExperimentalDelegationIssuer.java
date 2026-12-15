package it.unipi.monstertamers.encounterservice.client;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;

import it.unipi.monstertamers.encounterservice.Json;
import it.unipi.monstertamers.encounterservice.delegation.DelegatedCredentials;
import it.unipi.monstertamers.encounterservice.delegation.DelegatedCredentials.Grant;
import it.unipi.monstertamers.encounterservice.delegation.DelegatedCredentials.State;
import tools.jackson.databind.JsonNode;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.json.JsonMapper;

/** Test-classpath adapter for the proposed private issuer API. */
public final class ExperimentalDelegationIssuer implements DelegatedCredentials.Issuer {
	private static final JsonMapper RESPONSE_MAPPER = JsonMapper.builder()
			.enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();

	private final URI base;
	private final HttpClient http;
	private final String authorization;
	private final Duration timeout;

	public ExperimentalDelegationIssuer(URI base, Path certificate, String clientId, Path secretFile) {
		this(base, certificate, clientId, secretFile, Duration.ofSeconds(10));
	}

	ExperimentalDelegationIssuer(URI base, Path certificate, String clientId, Path secretFile, Duration timeout) {
		if (!"https".equals(base.getScheme()) || base.getHost() == null || base.getUserInfo() != null
				|| base.getQuery() != null || base.getFragment() != null
				|| !base.getPath().matches("/auth/realms/[A-Za-z0-9._-]+/encounter-delegations/")) {
			throw new IllegalArgumentException("Expected the private HTTPS delegation endpoint");
		}
		if (clientId == null || !clientId.matches("[A-Za-z0-9._-]{1,128}")
				|| timeout.isNegative() || timeout.isZero() || timeout.compareTo(Duration.ofSeconds(10)) > 0) {
			throw new IllegalArgumentException("Invalid issuer client configuration");
		}
		try (var input = Files.newInputStream(secretFile)) {
			byte[] bytes = input.readNBytes(4097);
			String secret = new String(bytes, StandardCharsets.UTF_8).strip();
			if (bytes.length > 4096 || secret.isEmpty() || secret.chars().anyMatch(c -> c < 33 || c > 126)) {
				throw new IllegalArgumentException("Invalid issuer client secret file");
			}
			authorization = "Basic " + Base64.getEncoder().encodeToString((clientId + ":" + secret).getBytes(StandardCharsets.UTF_8));
		}
		catch (IOException error) {
			throw new IllegalArgumentException("Issuer client secret file is unavailable");
		}
		this.base = base;
		this.http = PinnedTls.create(certificate);
		this.timeout = timeout;
	}

	@Override
	public Optional<Grant> recover(UUID encounterId) {
		Reply reply = send("GET", "reservations/" + encounterId, null);
		if (reply.status() == 404) {
			return Optional.empty();
		}
		require(reply, 200);
		return Optional.of(grant(reply.body()));
	}

	@Override
	public Grant reserve(UUID encounterId, String browserProof) {
		if (browserProof == null || browserProof.isBlank() || browserProof.length() > 8192
				|| browserProof.chars().anyMatch(c -> c <= 32 || c >= 127)) {
			throw new RemoteCallException(401, "AUTHORIZATION_REQUIRED", true);
		}
		Reply reply = send("PUT", "reservations/" + encounterId,
				Json.object().put("rulesVersion", "v1.0").put("userToken", browserProof));
		require(reply, 200, 201);
		return grant(reply.body());
	}

	@Override
	public String token(UUID grantId, String operation) {
		if (!Set.of("player-snapshot", "team-snapshot", "capture-write", "capture-read", "standing-write", "standing-read").contains(operation)) {
			throw new IllegalArgumentException("Unsupported delegation operation");
		}
		Reply reply = send("POST", "grants/" + grantId + "/token", Json.object().put("operation", operation));
		require(reply, 200);
		JsonNode body = reply.body();
		if (body.size() != 3 || !"Bearer".equals(text(body, "token_type")) || !body.path("expires_in").isIntegralNumber()
				|| !body.path("expires_in").canConvertToLong() || body.path("expires_in").longValue() < 1
				|| body.path("expires_in").longValue() > 60) {
			throw RemoteCallException.unavailable();
		}
		String token = text(body, "access_token");
		if (token.length() > 16384 || token.chars().anyMatch(c -> c <= 32 || c >= 127)) {
			throw RemoteCallException.unavailable();
		}
		return token;
	}

	@Override
	public void close(UUID grantId) {
		Reply reply = send("DELETE", "grants/" + grantId, null);
		require(reply, 200);
		Grant closed = grant(reply.body());
		if (!grantId.equals(closed.grantId()) || closed.state() != State.CLOSED) {
			throw RemoteCallException.unavailable();
		}
	}

	private record Reply(int status, JsonNode body) { }

	private Reply send(String method, String path, JsonNode body) {
		var request = HttpRequest.newBuilder(base.resolve(path)).timeout(timeout)
				.header("Authorization", authorization).header("Accept", "application/json");
		if (body != null) {
			request.header("Content-Type", "application/json").method(method,
					HttpRequest.BodyPublishers.ofString(Json.write(body), StandardCharsets.UTF_8));
		}
		else {
			request.method(method, HttpRequest.BodyPublishers.noBody());
		}
		try {
			var reply = DelegationBoundedHttp.send(http, request.build(), timeout, 32768);
			if (reply.statusCode() / 100 != 2) {
				return new Reply(reply.statusCode(), null);
			}
			String contentType = reply.headers().firstValue("Content-Type").orElse("");
			if (!contentType.split(";", 2)[0].strip().equalsIgnoreCase("application/json")) {
				throw RemoteCallException.unavailable();
			}
			JsonNode parsed = RESPONSE_MAPPER.readTree(reply.body());
			if (parsed == null || !parsed.isObject()) {
				throw RemoteCallException.unavailable();
			}
			return new Reply(reply.statusCode(), parsed);
		}
		catch (InterruptedException error) {
			Thread.currentThread().interrupt();
			throw RemoteCallException.unavailable();
		}
		catch (ExecutionException | TimeoutException | RuntimeException error) {
			if (error instanceof RemoteCallException remote) {
				throw remote;
			}
			throw RemoteCallException.unavailable();
		}
	}

	private static Grant grant(JsonNode body) {
		try {
			if (body.size() != 6) {
				throw RemoteCallException.unavailable();
			}
			long created = seconds(body, "createdAt"), expires = seconds(body, "expiresAt");
			State state = State.valueOf(text(body, "status"));
			if (created < 1 || expires <= created || state == State.AUTHORIZATION_REQUIRED) {
				throw RemoteCallException.unavailable();
			}
			return new Grant(id(body, "grantId"), id(body, "reservationId"), id(body, "playerId"),
					Instant.ofEpochSecond(created), Instant.ofEpochSecond(expires), state);
		}
		catch (IllegalArgumentException | java.time.DateTimeException error) {
			throw RemoteCallException.unavailable();
		}
	}

	private static UUID id(JsonNode body, String key) {
		String value = text(body, key);
		UUID id = UUID.fromString(value);
		if (!id.toString().equals(value)) {
			throw RemoteCallException.unavailable();
		}
		return id;
	}

	private static long seconds(JsonNode body, String key) {
		JsonNode value = body.path(key);
		if (!value.isIntegralNumber() || !value.canConvertToLong()) {
			throw RemoteCallException.unavailable();
		}
		return value.longValue();
	}

	private static String text(JsonNode body, String key) {
		JsonNode value = body.path(key);
		if (!value.isString() || value.stringValue().isBlank()) {
			throw RemoteCallException.unavailable();
		}
		return value.stringValue();
	}

	private static void require(Reply reply, int... statuses) {
		for (int status : statuses) {
			if (reply.status() == status) {
				return;
			}
		}
		throw new RemoteCallException(reply.status(), "DELEGATION_UNAVAILABLE",
				reply.status() == 408 || reply.status() == 429 || reply.status() >= 500);
	}
}
