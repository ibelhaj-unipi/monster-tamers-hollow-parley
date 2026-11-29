package it.unipi.monstertamers.collectionservice.persistence;

import java.util.UUID;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OwnedMonsterRepository extends JpaRepository<OwnedMonster, UUID> {

	java.util.List<OwnedMonster> findAllByPlayerIdOrderByObtainedAtAsc(UUID playerId);

	java.util.Optional<OwnedMonster> findByIdAndPlayerId(UUID id, UUID playerId);

	boolean existsByPlayerIdAndSpeciesId(UUID playerId, UUID speciesId);

	java.util.Optional<OwnedMonster> findByPlayerIdAndSpeciesId(UUID playerId, UUID speciesId);

	@Modifying(clearAutomatically = true, flushAutomatically = true)
	@Query("""
			UPDATE OwnedMonster monster
			SET monster.nickname = :nickname, monster.entryVersion = monster.entryVersion + 1
			WHERE monster.id = :monsterId AND monster.playerId = :playerId AND monster.entryVersion = :entryVersion
			""")
	int updateNicknameByIdAndPlayerIdAndEntryVersion(@Param("monsterId") UUID monsterId,
			@Param("playerId") UUID playerId, @Param("entryVersion") long entryVersion,
			@Param("nickname") String nickname);

}
