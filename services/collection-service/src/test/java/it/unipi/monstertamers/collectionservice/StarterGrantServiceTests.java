package it.unipi.monstertamers.collectionservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import it.unipi.monstertamers.collectionservice.collection.OnboardingSource;
import it.unipi.monstertamers.collectionservice.collection.OnboardingSourceClient;
import it.unipi.monstertamers.collectionservice.collection.StarterGrantDtos;
import it.unipi.monstertamers.collectionservice.collection.StarterGrantService;
import it.unipi.monstertamers.collectionservice.collection.StarterGrantWriter;
import it.unipi.monstertamers.collectionservice.persistence.StarterGrantReceipt;
import it.unipi.monstertamers.collectionservice.persistence.StarterGrantReceiptRepository;

class StarterGrantServiceTests {
	private static final UUID PLAYER_ID = UUID.fromString("30000000-0000-4000-8000-000000000001");
	private static final UUID GRANT_ID = UUID.fromString("50000000-0000-4000-8000-000000000001");
	private static final String DIGEST = "74b5c2155886f520e9dd24b5ae1dba9681386d521d46425f961a0ebfc5d7c586";
	private static final StarterGrantDtos.StarterRequest REQUEST = new StarterGrantDtos.StarterRequest(GRANT_ID, "v1.0", DIGEST);

	@Test
	void replaysReceiptBeforeReadingPlayerSource() {
		StarterGrantReceiptRepository receipts = mock(StarterGrantReceiptRepository.class);
		OnboardingSourceClient source = mock(OnboardingSourceClient.class);
		StarterGrantWriter writer = mock(StarterGrantWriter.class);
		StarterGrantReceipt receipt = receipt();
		when(receipts.findByPlayerId(PLAYER_ID)).thenReturn(Optional.empty()).thenReturn(Optional.of(receipt));
		when(source.read(PLAYER_ID)).thenReturn(new OnboardingSource(PLAYER_ID, GRANT_ID, "v1.0", DIGEST, true, true));
		when(writer.create(PLAYER_ID, REQUEST)).thenReturn(receipt);
		StarterGrantService service = new StarterGrantService(receipts, source, writer);

		assertThat(service.grant(PLAYER_ID, REQUEST).created()).isTrue();
		StarterGrantService.GrantResult replay = service.grant(PLAYER_ID, REQUEST);
		assertThat(replay.created()).isFalse();
		assertThat(replay.receipt().receiptId()).isEqualTo(receipt.getReceiptId());
		verify(source).read(PLAYER_ID);
		verify(writer).create(PLAYER_ID, REQUEST);
	}

	@Test
	void rejectsUnverifiedSourceWithoutWritingAnyGrant() {
		StarterGrantReceiptRepository receipts = mock(StarterGrantReceiptRepository.class);
		OnboardingSourceClient source = mock(OnboardingSourceClient.class);
		StarterGrantWriter writer = mock(StarterGrantWriter.class);
		when(receipts.findByPlayerId(PLAYER_ID)).thenReturn(Optional.empty());
		when(source.read(PLAYER_ID)).thenReturn(new OnboardingSource(PLAYER_ID, GRANT_ID, "v1.0", DIGEST, false, true));
		StarterGrantService service = new StarterGrantService(receipts, source, writer);

		assertThatThrownBy(() -> service.grant(PLAYER_ID, REQUEST)).isInstanceOf(ResponseStatusException.class);
		verify(writer, never()).create(PLAYER_ID, REQUEST);
	}

	@Test
	void missingPlayerSourceReturnsForbiddenWithoutPersistingAReceiptOrGrant() {
		StarterGrantReceiptRepository receipts = mock(StarterGrantReceiptRepository.class);
		OnboardingSourceClient source = mock(OnboardingSourceClient.class);
		StarterGrantWriter writer = mock(StarterGrantWriter.class);
		when(receipts.findByPlayerId(PLAYER_ID)).thenReturn(Optional.empty());
		when(source.read(PLAYER_ID)).thenThrow(new ResponseStatusException(
				org.springframework.http.HttpStatus.FORBIDDEN, "Player onboarding source does not authorize this grant"));
		StarterGrantService service = new StarterGrantService(receipts, source, writer);

		assertThatThrownBy(() -> service.grant(PLAYER_ID, REQUEST))
				.isInstanceOfSatisfying(ResponseStatusException.class,
						exception -> assertThat(exception.getStatusCode()).isEqualTo(org.springframework.http.HttpStatus.FORBIDDEN));
		verify(writer, never()).create(PLAYER_ID, REQUEST);
		verify(receipts, never()).save(any());
	}

	@Test
	void recoversTheCommittedReceiptWhenConcurrentWriterFindsStarterOwnership() {
		StarterGrantReceiptRepository receipts = mock(StarterGrantReceiptRepository.class);
		OnboardingSourceClient source = mock(OnboardingSourceClient.class);
		StarterGrantWriter writer = mock(StarterGrantWriter.class);
		StarterGrantReceipt committed = receipt();
		when(receipts.findByPlayerId(PLAYER_ID)).thenReturn(Optional.empty()).thenReturn(Optional.of(committed));
		when(source.read(PLAYER_ID)).thenReturn(new OnboardingSource(PLAYER_ID, GRANT_ID, "v1.0", DIGEST, true, true));
		when(writer.create(PLAYER_ID, REQUEST)).thenThrow(new ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT));
		StarterGrantService service = new StarterGrantService(receipts, source, writer);

		StarterGrantService.GrantResult replay = service.grant(PLAYER_ID, REQUEST);
		assertThat(replay.created()).isFalse();
		assertThat(replay.receipt().receiptId()).isEqualTo(committed.getReceiptId());
	}

	private static StarterGrantReceipt receipt() {
		StarterGrantReceipt receipt = mock(StarterGrantReceipt.class);
		when(receipt.getReceiptId()).thenReturn(UUID.fromString("50000000-0000-4000-8000-000000000002"));
		when(receipt.getPlayerId()).thenReturn(PLAYER_ID);
		when(receipt.getGrantId()).thenReturn(GRANT_ID);
		when(receipt.getRulesVersion()).thenReturn("v1.0");
		when(receipt.getStarterPolicyDigest()).thenReturn(DIGEST);
		when(receipt.getStarterSpeciesOne()).thenReturn("Mossgrum");
		when(receipt.getStarterSpeciesTwo()).thenReturn("Quillwick");
		when(receipt.getStarterSpeciesThree()).thenReturn("Glimmoth");
		when(receipt.getCollectionVersion()).thenReturn(UUID.fromString("60000000-0000-4000-8000-000000000001"));
		when(receipt.getCommittedAt()).thenReturn(java.time.OffsetDateTime.parse("2026-11-14T00:00:00Z"));
		return receipt;
	}
}
