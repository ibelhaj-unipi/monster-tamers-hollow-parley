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

	@Modifying
	@Query(value = """
			INSERT INTO collection_service.owned_monster
			    (id, player_id, species_id, bond, obtained_source, source_reference)
			VALUES (:id, :playerId, :speciesId, 1, 'REWARD', :key)
			ON CONFLICT DO NOTHING
			""", nativeQuery = true)
	int insertReward(@Param("id") UUID id, @Param("playerId") UUID playerId,
			@Param("speciesId") UUID speciesId, @Param("key") String key);

	@Query("""
			SELECT m.id FROM OwnedMonster m
			WHERE m.playerId = :playerId AND m.obtainedSource = REWARD
			    AND m.sourceReference = :key AND m.species.id = :speciesId
			""")
	java.util.Optional<UUID> findRewardId(@Param("playerId") UUID playerId,
			@Param("speciesId") UUID speciesId, @Param("key") String key);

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
