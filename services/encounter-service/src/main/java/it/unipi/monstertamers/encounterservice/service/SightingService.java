package it.unipi.monstertamers.encounterservice.service;

import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import it.unipi.monstertamers.encounterservice.EncounterProperties;
import it.unipi.monstertamers.encounterservice.Json;
import it.unipi.monstertamers.encounterservice.api.ApiException;
import it.unipi.monstertamers.encounterservice.persistence.Sighting;
import it.unipi.monstertamers.encounterservice.persistence.SightingRepository;
import it.unipi.monstertamers.encounterservice.rules.Tiers;

@Service
public class SightingService {

	/** The public wire shape: hidden jitters and rarity draws are never exposed here. */
	public record PublicSighting(UUID sightingId, int sightingVersion, UUID speciesId, int tier, String rulesVersion) {

		static PublicSighting of(Sighting sighting) {
			return new PublicSighting(sighting.sightingId(), sighting.sightingVersion(), sighting.speciesId(),
					sighting.tier(), sighting.rulesVersion());
		}

	}

	public record Created(boolean created, PublicSighting sighting) {
	}

	private final SightingRepository sightings;
	private final SightingGenerator generator;
	private final EncounterProperties properties;
	private final TransactionTemplate transactions;

	public SightingService(SightingRepository sightings, SightingGenerator generator, EncounterProperties properties,
			TransactionTemplate transactions) {
		this.sightings = sightings;
		this.generator = generator;
		this.properties = properties;
		this.transactions = transactions;
	}

	/** GET never generates: it only reads the caller's OPEN sighting. */
	public Optional<PublicSighting> open(PlayerContext player) {
		return sightings.findLive(player.playerId())
			.filter(sighting -> Sighting.OPEN.equals(sighting.status()))
			.map(PublicSighting::of);
	}

	public Created request(PlayerContext player, String key, int tier, String rulesVersion) {
		if (!Keys.valid(key) || rulesVersion == null || tier < 1 || tier > 3) {
			throw ApiException.invalid();
		}
		String digest = Json.sha256("sighting|" + tier + "|" + rulesVersion);

		// Replay lookup precedes mutable validation.
		var replay = sightings.findRequest(player.playerId(), key);
		if (replay.isPresent()) {
			if (!replay.get().requestDigest().equals(digest)) {
				throw new ApiException(409, "KEY_CONFLICT", false);
			}
			return new Created(false, sightings.find(replay.get().sightingId(), player.playerId())
				.map(PublicSighting::of).orElseThrow(ApiException::notFound));
		}
		Optional<Created> existing = existing(player);
		if (existing.isPresent()) {
			return existing.get();
		}
		if (!properties.rulesVersion().equals(rulesVersion)) {
			throw new ApiException(409, "RULESET_MISMATCH", false);
		}
		if (Tiers.minimumRank(tier) > player.rank()) {
			throw new ApiException(422, "NOT_READY", false);
		}

		SightingGenerator.Draw draw = generator.draw(tier);
		Sighting sighting = new Sighting(UUID.randomUUID(), player.playerId(), 1, draw.species().id(), draw.rarity(),
				tier, properties.rulesVersion(), properties.contentVersion(), draw.jitter(), Sighting.OPEN, null);
		try {
			// Persist before returning: the draws exist durably before the caller sees the sighting.
			transactions.executeWithoutResult(status -> {
				sightings.insert(sighting);
				sightings.insertRequest(player.playerId(), key, digest, sighting.sightingId());
			});
		}
		catch (DuplicateKeyException race) {
			return existing(player).orElseThrow(() -> new ApiException(409, "KEY_CONFLICT", false));
		}
		return new Created(true, PublicSighting.of(sighting));
	}

	private Optional<Created> existing(PlayerContext player) {
		Optional<Sighting> live = sightings.findLive(player.playerId());
		if (live.isEmpty()) {
			return Optional.empty();
		}
		if (!Sighting.OPEN.equals(live.get().status())) {
			throw new ApiException(409, "GAMEPLAY_IN_PROGRESS", false);
		}
		return Optional.of(new Created(false, PublicSighting.of(live.get())));
	}

}
