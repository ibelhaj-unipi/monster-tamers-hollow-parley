package it.unipi.monstertamers.collectionservice.collection;

import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import it.unipi.monstertamers.collectionservice.persistence.ObtainedSource;
import it.unipi.monstertamers.collectionservice.persistence.OwnedMonster;
import it.unipi.monstertamers.collectionservice.persistence.OwnedMonsterRepository;
import it.unipi.monstertamers.collectionservice.persistence.Species;
import it.unipi.monstertamers.collectionservice.persistence.SpeciesRepository;
import it.unipi.monstertamers.collectionservice.persistence.StarterGrantReceipt;
import it.unipi.monstertamers.collectionservice.persistence.StarterGrantReceiptRepository;

@Service
public class StarterGrantWriter {
	static final List<String> STARTER_NAMES = List.of("Mossgrum", "Quillwick", "Glimmoth");

	private final StarterGrantReceiptRepository receipts;
	private final OwnedMonsterRepository monsters;
	private final SpeciesRepository species;
	private final Clock clock;

	public StarterGrantWriter(StarterGrantReceiptRepository receipts, OwnedMonsterRepository monsters,
			SpeciesRepository species, Clock clock) {
		this.receipts = receipts;
		this.monsters = monsters;
		this.species = species;
		this.clock = clock;
	}

	@Transactional
	public StarterGrantReceipt create(UUID playerId, StarterGrantDtos.StarterRequest request) {
		List<Species> catalogueEntries = species.findAllByNameIn(STARTER_NAMES);
		if (catalogueEntries.size() != STARTER_NAMES.size()) {
			throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Starter catalogue is unavailable");
		}
		Map<String, Species> byName = catalogueEntries.stream().collect(Collectors.toMap(Species::getName, Function.identity()));
		for (String name : STARTER_NAMES) {
			Species starterSpecies = byName.get(name);
			if (monsters.existsByPlayerIdAndSpeciesId(playerId, starterSpecies.getId())) {
				throw new ResponseStatusException(HttpStatus.CONFLICT, "Starter ownership conflicts with existing collection");
			}
		}

		UUID collectionVersion = UUID.randomUUID();
		StarterGrantReceipt receipt = new StarterGrantReceipt(UUID.randomUUID(), playerId, request.grantId(),
				request.rulesVersion(), request.starterPolicyDigest(), collectionVersion,
				OffsetDateTime.ofInstant(clock.instant().truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC));
		receipts.saveAndFlush(receipt);
		OffsetDateTime obtainedAt = OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
		List<OwnedMonster> newMonsters = STARTER_NAMES.stream().map(name -> new OwnedMonster(UUID.randomUUID(), playerId,
				byName.get(name), null, 1, obtainedAt, ObtainedSource.STARTER, request.grantId().toString())).toList();
		monsters.saveAllAndFlush(newMonsters);
		return receipt;
	}
}
