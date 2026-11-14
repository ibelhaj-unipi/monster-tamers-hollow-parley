package it.unipi.monstertamers.collectionservice.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface StarterGrantReceiptRepository extends JpaRepository<StarterGrantReceipt, UUID> {
	Optional<StarterGrantReceipt> findByPlayerId(UUID playerId);
}
