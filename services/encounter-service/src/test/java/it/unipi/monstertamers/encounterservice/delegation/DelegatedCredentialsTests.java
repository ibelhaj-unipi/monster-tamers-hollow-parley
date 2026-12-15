package it.unipi.monstertamers.encounterservice.delegation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import it.unipi.monstertamers.encounterservice.client.RemoteCallException;
import it.unipi.monstertamers.encounterservice.delegation.DelegatedCredentials.*;

class DelegatedCredentialsTests {

	final UUID encounter = UUID.randomUUID();
	final UUID player = UUID.randomUUID();
	final Instant now = Instant.parse("2026-12-15T12:00:00Z");
	final Store store = mock(Store.class);
	final Issuer issuer = mock(Issuer.class);
	final Grant grant = new Grant(UUID.randomUUID(), encounter, player, now.minusSeconds(30), now.plusSeconds(60), State.ACTIVE);
	final Binding binding = new Binding(grant, "https://identity.example/realms/game", "encounter-service");
	final DelegatedCredentials broker = new DelegatedCredentials(store, issuer, Clock.fixed(now, ZoneOffset.UTC), binding.issuer(), binding.clientId());

	@BeforeEach
	void setup() {
		when(store.eligible(any(), any(), anyBoolean())).thenReturn(true);
		when(store.find(encounter)).thenReturn(Optional.empty());
		when(store.insert(any())).thenAnswer(call -> call.getArgument(0));
		when(issuer.recover(encounter)).thenReturn(Optional.empty());
		when(issuer.reserve(encounter, "browser-proof")).thenReturn(grant);
		when(issuer.token(any(), any())).thenReturn("signed-service-token");
	}

	@Test
	void freshGrantIsSavedBeforeAnyTokenOrRecipientCall() {
		assertThat(call(Operation.PLAYER_SNAPSHOT, "browser-proof")).isEqualTo("signed-service-token");
		var order = inOrder(store, issuer);
		order.verify(store).eligible(encounter, player, true);
		order.verify(issuer).recover(encounter);
		order.verify(issuer).reserve(encounter, "browser-proof");
		order.verify(store).insert(binding);
		order.verify(issuer).token(grant.grantId(), "player-snapshot");
	}

	@Test
	void lostReservationAcknowledgementRecoversOriginalGrant() {
		when(issuer.recover(encounter)).thenReturn(Optional.empty(), Optional.of(grant));
		when(issuer.reserve(encounter, "browser-proof")).thenThrow(RemoteCallException.unavailable());
		assertThat(call(Operation.TEAM_SNAPSHOT, "browser-proof")).isEqualTo("signed-service-token");
		verify(issuer, times(1)).reserve(encounter, "browser-proof");
		verify(store).insert(binding);
	}

	@Test
	void restartedWorkerRecoversWithoutBrowserProof() {
		when(issuer.recover(encounter)).thenReturn(Optional.of(grant));
		assertThat(call(Operation.CAPTURE_READ, null)).isEqualTo("signed-service-token");
		verify(issuer, never()).reserve(any(), any());
		verify(issuer).token(grant.grantId(), "capture-read");
	}

	@Test
	void workerCannotCreateNewGrantEvenIfPassedBrowserProof() {
		assertRequired(() -> call(Operation.STANDING_WRITE, "browser-proof"));
		verify(issuer, never()).reserve(any(), any());
		verify(issuer, never()).token(any(), any());
	}

	@Test
	void expirationAtExactDeadlineRetainsPendingIntentAndNeverRenews() {
		Grant expired = new Grant(grant.grantId(), encounter, player, now.minusSeconds(30), now, State.ACTIVE);
		when(store.find(encounter)).thenReturn(Optional.of(new Binding(expired, binding.issuer(), binding.clientId())));
		assertRequired(() -> call(Operation.STANDING_WRITE, null));
		verify(store).authorizationRequired(encounter);
		verifyNoInteractions(issuer);
		verify(store, never()).closed(any());
	}

	@Test
	void recipientTargetAndPlayerCannotBeSubstituted() {
		var credentials = broker.forCall(encounter, player, Operation.CAPTURE_WRITE, null);
		assertRequired(() -> credentials.bearer("player", player));
		assertRequired(() -> credentials.bearer("collection", UUID.randomUUID()));
		verifyNoInteractions(issuer);
	}

	@Test
	void rejectedAdmissionAndAbsentResultsCannotObtainTokens() {
		when(store.eligible(any(), any(), anyBoolean())).thenReturn(false);
		assertRequired(() -> call(Operation.PLAYER_SNAPSHOT, "browser-proof"));
		assertRequired(() -> call(Operation.CAPTURE_WRITE, null));
		verifyNoInteractions(issuer);
	}

	@Test
	void wrongPlayerReceiptIsNeverPersisted() {
		when(issuer.recover(encounter)).thenReturn(Optional.of(new Grant(grant.grantId(), encounter,
				UUID.randomUUID(), grant.createdAt(), grant.expiresAt(), State.ACTIVE)));
		assertRequired(() -> call(Operation.CAPTURE_WRITE, null));
		verify(store, never()).insert(any());
		verify(issuer, never()).token(any(), any());
	}

	@Test
	void issuerOrClientConfigurationChangeRequiresAuthorization() {
		when(store.find(encounter)).thenReturn(Optional.of(new Binding(grant, "https://different.example", binding.clientId())));
		assertRequired(() -> call(Operation.CAPTURE_WRITE, null));
		verifyNoInteractions(issuer);
	}

	@Test
	void inactiveIssuerGrantBecomesDurableAuthorizationRequired() {
		when(store.find(encounter)).thenReturn(Optional.of(binding));
		when(issuer.token(any(), any())).thenThrow(new RemoteCallException(403, "delegation_inactive", false));
		assertRequired(() -> call(Operation.CAPTURE_WRITE, null));
		verify(store).authorizationRequired(encounter);
		verify(store, never()).closed(any());
	}

	@Test
	void issuerOutageRemainsRetryableWithoutChangingGrant() {
		when(store.find(encounter)).thenReturn(Optional.of(binding));
		when(issuer.token(any(), any())).thenThrow(RemoteCallException.unavailable());
		assertThatThrownBy(() -> call(Operation.STANDING_READ, null)).isInstanceOfSatisfying(RemoteCallException.class,
				error -> assertThat(error.retryable()).isTrue());
		verify(store, never()).authorizationRequired(any());
		verify(store, never()).closed(any());
	}

	@Test
	void closureWaitsForDurableReconciliationAndRetriesLostAcknowledgement() {
		assertRequired(() -> broker.closeReconciled(encounter, player));
		verifyNoInteractions(issuer);
		when(store.reconciled(encounter, player)).thenReturn(true);
		when(store.find(encounter)).thenReturn(Optional.of(binding));
		doThrow(RemoteCallException.unavailable()).doNothing().when(issuer).close(grant.grantId());
		assertThatThrownBy(() -> broker.closeReconciled(encounter, player)).isInstanceOf(RemoteCallException.class);
		verify(store, never()).closed(any());
		broker.closeReconciled(encounter, player);
		verify(issuer, times(2)).close(grant.grantId());
		verify(store).closed(encounter);
	}

	@Test
	void persistedGrantCannotBeReboundAfterConcurrentInsertion() {
		Grant other = new Grant(UUID.randomUUID(), encounter, player, grant.createdAt(), grant.expiresAt(), State.ACTIVE);
		when(store.insert(any())).thenReturn(new Binding(other, binding.issuer(), binding.clientId()));
		assertRequired(() -> call(Operation.PLAYER_SNAPSHOT, "browser-proof"));
		verify(issuer, never()).token(any(), any());
	}

	@Test
	void everyOperationUsesAnExplicitRecipientAndScopeSelector() {
		when(store.find(encounter)).thenReturn(Optional.of(binding));
		for (Operation operation : Operation.values()) {
			assertThat(call(operation, null)).isEqualTo("signed-service-token");
			verify(issuer).token(grant.grantId(), operation.wire);
		}
	}

	private String call(Operation operation, String proof) {
		return broker.forCall(encounter, player, operation, proof).bearer(operation.target, player);
	}

	private static void assertRequired(Runnable operation) {
		assertThatThrownBy(operation::run).isInstanceOfSatisfying(RemoteCallException.class, error -> {
			assertThat(error.code()).isEqualTo("AUTHORIZATION_REQUIRED");
			assertThat(error.retryable()).isTrue();
		});
	}
}
