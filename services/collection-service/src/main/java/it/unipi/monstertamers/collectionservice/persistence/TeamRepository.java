package it.unipi.monstertamers.collectionservice.persistence;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface TeamRepository extends JpaRepository<Team, UUID> {
	java.util.Optional<Team> findByPlayerId(UUID playerId);
}
