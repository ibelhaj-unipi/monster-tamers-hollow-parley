package it.unipi.monstertamers.collectionservice.persistence;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Pageable;

public interface SpeciesRepository extends JpaRepository<Species, UUID> {
	java.util.Optional<Species> findByName(String name);

	java.util.List<Species> findAllByNameIn(java.util.Collection<String> names);

	java.util.List<Species> findAllByOrderByIdAsc(Pageable pageable);

	java.util.List<Species> findByIdGreaterThanOrderByIdAsc(UUID id, Pageable pageable);

}
