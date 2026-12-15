package it.unipi.monstertamers.collectionservice.collection;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import it.unipi.monstertamers.collectionservice.persistence.OwnedMonsterRepository;
import it.unipi.monstertamers.collectionservice.persistence.SpeciesRepository;

@Service
public class MonsterGrantService {
	private final OwnedMonsterRepository monsters;
	private final SpeciesRepository species;

	public MonsterGrantService(OwnedMonsterRepository monsters, SpeciesRepository species) {
		this.monsters = monsters;
		this.species = species;
	}

	public record Receipt(UUID playerId, UUID monsterId, UUID speciesId, String idempotencyKey) { }
	public record Result(boolean created, Receipt receipt) { }

	@Transactional(isolation = Isolation.READ_COMMITTED)
	public Result grant(UUID playerId, UUID speciesId, String key) {
		if (!species.existsById(speciesId)) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Species not found");
		}
		UUID monsterId = UUID.randomUUID();
		boolean created = monsters.insertReward(monsterId, playerId, speciesId, key) == 1;
		if (!created) {
			// A separate statement sees the winning transaction after ON CONFLICT waited for it.
			monsterId = monsters.findRewardId(playerId, speciesId, key)
					.orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
							"Grant key or species already used for a different grant"));
		}
		return new Result(created, new Receipt(playerId, monsterId, speciesId, key));
	}
}
