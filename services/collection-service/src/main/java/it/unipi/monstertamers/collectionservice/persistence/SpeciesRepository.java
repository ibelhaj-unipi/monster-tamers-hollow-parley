package it.unipi.monstertamers.collectionservice.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface SpeciesRepository extends JpaRepository<Species, UUID> {

	Optional<Species> findByName(String name);

}
