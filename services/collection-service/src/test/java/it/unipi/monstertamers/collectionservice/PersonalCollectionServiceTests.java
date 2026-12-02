package it.unipi.monstertamers.collectionservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import it.unipi.monstertamers.collectionservice.collection.PersonalCollectionService;
import it.unipi.monstertamers.collectionservice.persistence.OwnedMonster;
import it.unipi.monstertamers.collectionservice.persistence.OwnedMonsterRepository;
import it.unipi.monstertamers.collectionservice.persistence.Species;

class PersonalCollectionServiceTests {
	private static final UUID PLAYER_ONE = UUID.fromString("30000000-0000-4000-8000-000000000001");
	private static final UUID PLAYER_TWO = UUID.fromString("30000000-0000-4000-8000-000000000002");
	private static final UUID MONSTER_ID = UUID.fromString("40000000-0000-4000-8000-000000000001");
	private static final UUID SPECIES_ID = UUID.fromString("10000000-0000-4000-8000-000000000001");

	@Test
	void queriesTheOwnerAndReturnsNotFoundForEveryOtherPlayer() {
		OwnedMonsterRepository repository = mock(OwnedMonsterRepository.class);
		PersonalCollectionService service = new PersonalCollectionService(repository);
		OwnedMonster monster = monster();
		when(repository.findByIdAndPlayerId(MONSTER_ID, PLAYER_ONE)).thenReturn(Optional.of(monster));
		when(repository.findByIdAndPlayerId(MONSTER_ID, PLAYER_TWO)).thenReturn(Optional.empty());

		assertThat(service.get(PLAYER_ONE, MONSTER_ID).species().name()).isEqualTo("Mossgrum");
		assertThatThrownBy(() -> service.get(PLAYER_TWO, MONSTER_ID))
				.isInstanceOf(ResponseStatusException.class)
				.satisfies(exception -> assertThat(((ResponseStatusException) exception).getStatusCode().value()).isEqualTo(404));
		verify(repository).findByIdAndPlayerId(MONSTER_ID, PLAYER_ONE);
		verify(repository).findByIdAndPlayerId(MONSTER_ID, PLAYER_TWO);
	}

	@Test
	void changesNicknameWithAnOwnedVersionedColumnUpdate() {
		OwnedMonsterRepository repository = mock(OwnedMonsterRepository.class);
		PersonalCollectionService service = new PersonalCollectionService(repository);
		OwnedMonster monster = monster();
		when(repository.findByIdAndPlayerId(MONSTER_ID, PLAYER_ONE)).thenReturn(Optional.of(monster));
		when(repository.updateNicknameByIdAndPlayerIdAndEntryVersion(MONSTER_ID, PLAYER_ONE, 0, "Riverlight"))
				.thenReturn(1);

		service.changeNickname(PLAYER_ONE, MONSTER_ID, "  Riverlight  ");

		verify(repository).updateNicknameByIdAndPlayerIdAndEntryVersion(MONSTER_ID, PLAYER_ONE, 0, "Riverlight");
		verify(repository, org.mockito.Mockito.times(2)).findByIdAndPlayerId(MONSTER_ID, PLAYER_ONE);
	}

	@Test
	void rejectsNicknameUpdateWhenTheOwnedRowVersionChanged() {
		OwnedMonsterRepository repository = mock(OwnedMonsterRepository.class);
		PersonalCollectionService service = new PersonalCollectionService(repository);
		OwnedMonster monster = monster();
		when(repository.findByIdAndPlayerId(MONSTER_ID, PLAYER_ONE)).thenReturn(Optional.of(monster));
		when(repository.updateNicknameByIdAndPlayerIdAndEntryVersion(MONSTER_ID, PLAYER_ONE, 0, "Riverlight"))
				.thenReturn(0);

		assertThatThrownBy(() -> service.changeNickname(PLAYER_ONE, MONSTER_ID, "Riverlight"))
				.isInstanceOf(ResponseStatusException.class)
				.satisfies(exception -> assertThat(((ResponseStatusException) exception).getStatusCode().value()).isEqualTo(409));
	}

	private static OwnedMonster monster() {
		Species species = mock(Species.class);
		when(species.getId()).thenReturn(SPECIES_ID);
		when(species.getSpeciesVersion()).thenReturn("v1.0");
		when(species.getName()).thenReturn("Mossgrum");
		when(species.getImageReference()).thenReturn("catalogue/mossgrum.svg");
		when(species.getForce()).thenReturn(6);
		when(species.getCunning()).thenReturn(2);
		when(species.getEmpathy()).thenReturn(4);
		when(species.getHabitat()).thenReturn("MARSH");
		when(species.getTrait()).thenReturn("STEADFAST");
		when(species.getRarity()).thenReturn(it.unipi.monstertamers.collectionservice.persistence.Rarity.COMMON);
		OwnedMonster monster = mock(OwnedMonster.class);
		when(monster.getId()).thenReturn(MONSTER_ID);
		when(monster.getNickname()).thenReturn(null);
		when(monster.getBond()).thenReturn(1);
		when(monster.getObtainedAt()).thenReturn(OffsetDateTime.parse("2026-01-01T00:00:00Z"));
		when(monster.getSpecies()).thenReturn(species);
		return monster;
	}
}
