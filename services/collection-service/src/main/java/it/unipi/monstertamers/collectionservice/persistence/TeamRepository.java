package it.unipi.monstertamers.collectionservice.persistence;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TeamRepository extends JpaRepository<Team, UUID> {
	List<Team> findAllByPlayerIdOrderByCreatedAtAscIdAsc(UUID playerId);

	long countByPlayerId(UUID playerId);

	@Query("select count(t) > 0 from Team t where t.playerId = :playerId and lower(t.name) = lower(:name)")
	boolean existsByPlayerIdAndNameIgnoreCase(@Param("playerId") UUID playerId, @Param("name") String name);

	@Query("""
			select count(t) > 0 from Team t
			where t.playerId = :playerId and lower(t.name) = lower(:name) and t.id <> :id
			""")
	boolean existsByPlayerIdAndNameIgnoreCaseAndIdNot(@Param("playerId") UUID playerId,
			@Param("name") String name, @Param("id") UUID id);

	java.util.Optional<Team> findByIdAndPlayerId(UUID id, UUID playerId);
}
