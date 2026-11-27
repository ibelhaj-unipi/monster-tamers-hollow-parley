package it.unipi.monstertamers.collectionservice.collection;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import it.unipi.monstertamers.collectionservice.persistence.OwnedMonster;
import it.unipi.monstertamers.collectionservice.persistence.OwnedMonsterRepository;

@Service
@Transactional(readOnly = true)
public class PersonalCollectionService {
	private final OwnedMonsterRepository monsters;

	public PersonalCollectionService(OwnedMonsterRepository monsters) {
		this.monsters = monsters;
	}

	public PersonalCollectionDtos.CollectionView list(UUID playerId) {
		List<PersonalCollectionDtos.MonsterView> items = monsters.findAllByPlayerIdOrderByObtainedAtAsc(playerId)
				.stream().map(PersonalCollectionDtos.MonsterView::from).toList();
		return new PersonalCollectionDtos.CollectionView(items);
	}

	public PersonalCollectionDtos.MonsterView get(UUID playerId, UUID monsterId) {
		return view(ownedMonster(playerId, monsterId));
	}

	@Transactional
	public PersonalCollectionDtos.MonsterView changeNickname(UUID playerId, UUID monsterId, String nickname) {
		OwnedMonster monster = ownedMonster(playerId, monsterId);
		String sanitizedNickname = NicknamePolicy.sanitize(nickname);
		int updatedRows = monsters.updateNicknameByIdAndPlayerIdAndEntryVersion(monsterId, playerId,
				monster.getEntryVersion(), sanitizedNickname);
		if (updatedRows != 1) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "The monster changed while its nickname was being updated");
		}
		return view(ownedMonster(playerId, monsterId));
	}

	private OwnedMonster ownedMonster(UUID playerId, UUID monsterId) {
		return monsters.findByIdAndPlayerId(monsterId, playerId)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
	}

	private PersonalCollectionDtos.MonsterView view(OwnedMonster monster) {
		return PersonalCollectionDtos.MonsterView.from(monster);
	}
}
