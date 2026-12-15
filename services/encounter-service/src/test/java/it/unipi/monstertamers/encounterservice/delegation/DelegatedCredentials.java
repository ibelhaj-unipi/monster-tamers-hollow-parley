package it.unipi.monstertamers.encounterservice.delegation;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import it.unipi.monstertamers.encounterservice.client.RemoteCallException;
import it.unipi.monstertamers.encounterservice.client.ServiceCredentials;

/** Experimental reservation authority. No browser proof or access token is persisted. */
public final class DelegatedCredentials {

	public enum Operation {
		PLAYER_SNAPSHOT("player-snapshot", ServiceCredentials.PLAYER, true),
		TEAM_SNAPSHOT("team-snapshot", ServiceCredentials.COLLECTION, true),
		CAPTURE_WRITE("capture-write", ServiceCredentials.COLLECTION, false),
		CAPTURE_READ("capture-read", ServiceCredentials.COLLECTION, false),
		STANDING_WRITE("standing-write", ServiceCredentials.PLAYER, false),
		STANDING_READ("standing-read", ServiceCredentials.PLAYER, false);

		final String wire;
		final String target;
		final boolean admission;

		Operation(String wire, String target, boolean admission) {
			this.wire = wire;
			this.target = target;
			this.admission = admission;
		}
	}

	public enum State { ACTIVE, EXPIRED, CLOSED, AUTHORIZATION_REQUIRED }

	public record Grant(UUID grantId, UUID encounterId, UUID playerId, Instant createdAt,
			Instant expiresAt, State state) { }

	public record Binding(Grant grant, String issuer, String clientId) { }

	public interface Issuer {
		Optional<Grant> recover(UUID encounterId);
		Grant reserve(UUID encounterId, String browserProof);
		String token(UUID grantId, String operation);
		void close(UUID grantId);
	}

	public interface Store {
		boolean eligible(UUID encounterId, UUID playerId, boolean admission);
		Optional<Binding> find(UUID encounterId);
		Binding insert(Binding binding);
		void authorizationRequired(UUID encounterId);
		boolean reconciled(UUID encounterId, UUID playerId);
		void closed(UUID encounterId);
	}

	private final Store store;
	private final Issuer remote;
	private final Clock clock;
	private final String issuer;
	private final String clientId;

	public DelegatedCredentials(Store store, Issuer remote, Clock clock, String issuer, String clientId) {
		this.store = store;
		this.remote = remote;
		this.clock = clock;
		this.issuer = issuer;
		this.clientId = clientId;
	}

	public ServiceCredentials forCall(UUID encounterId, UUID playerId, Operation operation, String browserProof) {
		return (target, actingPlayer) -> {
			if (!operation.target.equals(target) || !playerId.equals(actingPlayer)
					|| !store.eligible(encounterId, playerId, operation.admission)) {
				throw required();
			}
			Binding binding = store.find(encounterId).orElseGet(() -> recover(encounterId, playerId,
					operation.admission ? browserProof : null));
			validate(binding, encounterId, playerId);
			if (binding.grant().state() != State.ACTIVE || !clock.instant().isBefore(binding.grant().expiresAt())) {
				store.authorizationRequired(encounterId);
				throw required();
			}
			try {
				String token = remote.token(binding.grant().grantId(), operation.wire);
				if (token == null || token.isBlank() || token.length() > 16384
						|| token.chars().anyMatch(c -> c <= 32 || c >= 127)) {
					throw RemoteCallException.unavailable();
				}
				return token;
			}
			catch (RemoteCallException error) {
				if (error.status() == 401 || error.status() == 403 || error.status() == 404) {
					store.authorizationRequired(encounterId);
					throw required();
				}
				throw error;
			}
		};
	}

	private Binding recover(UUID encounterId, UUID playerId, String browserProof) {
		Optional<Grant> existing = remote.recover(encounterId);
		Grant grant;
		if (existing.isPresent()) {
			grant = existing.get();
		}
		else {
			if (browserProof == null || browserProof.isBlank()) {
				throw required();
			}
			try {
				grant = remote.reserve(encounterId, browserProof);
			}
			catch (RemoteCallException error) {
				if (!error.retryable()) {
					throw error;
				}
				// The issuer may have committed even when the acknowledgement was lost.
				grant = remote.recover(encounterId).orElseThrow(() -> error);
			}
		}
		Binding candidate = new Binding(grant, issuer, clientId);
		validate(candidate, encounterId, playerId);
		Binding stored = store.insert(candidate);
		validate(stored, encounterId, playerId);
		if (!stored.grant().grantId().equals(grant.grantId())
				|| !stored.grant().createdAt().equals(grant.createdAt())
				|| !stored.grant().expiresAt().equals(grant.expiresAt())) {
			throw required();
		}
		return stored;
	}

	private void validate(Binding binding, UUID encounterId, UUID playerId) {
		Grant grant = binding.grant();
		if (!issuer.equals(binding.issuer()) || !clientId.equals(binding.clientId())
				|| grant == null || grant.grantId() == null || !encounterId.equals(grant.encounterId())
				|| !playerId.equals(grant.playerId()) || grant.createdAt() == null || grant.expiresAt() == null
				|| !grant.expiresAt().isAfter(grant.createdAt()) || grant.state() == null) {
			throw required();
		}
	}

	public void closeReconciled(UUID encounterId, UUID playerId) {
		if (!store.reconciled(encounterId, playerId)) {
			throw required();
		}
		Binding binding = store.find(encounterId).orElseThrow(DelegatedCredentials::required);
		validate(binding, encounterId, playerId);
		if (binding.grant().state() != State.CLOSED) {
			remote.close(binding.grant().grantId());
			store.closed(encounterId);
		}
	}

	private static RemoteCallException required() {
		// SettlementService must retain its durable intent while authorization is unresolved.
		return new RemoteCallException(503, "AUTHORIZATION_REQUIRED", true);
	}
}
