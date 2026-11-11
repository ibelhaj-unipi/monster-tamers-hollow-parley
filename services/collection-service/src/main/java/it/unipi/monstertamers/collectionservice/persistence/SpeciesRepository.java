package it.unipi.monstertamers.collectionservice.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface SpeciesRepository extends JpaRepository<Species, UUID> {

	Optional<Species> findByName(String name);

	Page<Species> findAll(Pageable pageable);

}
