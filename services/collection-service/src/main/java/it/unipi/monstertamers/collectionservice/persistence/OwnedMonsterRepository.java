package it.unipi.monstertamers.collectionservice.persistence;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface OwnedMonsterRepository extends JpaRepository<OwnedMonster, UUID> {

	java.util.List<OwnedMonster> findAllByPlayerIdOrderByObtainedAtAsc(UUID playerId);

	java.util.Optional<OwnedMonster> findByIdAndPlayerId(UUID id, UUID playerId);

	boolean existsByPlayerIdAndSpeciesId(UUID playerId, UUID speciesId);

	java.util.Optional<OwnedMonster> findByPlayerIdAndSpeciesId(UUID playerId, UUID speciesId);

}
