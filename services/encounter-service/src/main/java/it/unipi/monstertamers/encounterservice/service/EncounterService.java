package it.unipi.monstertamers.encounterservice.service;

import java.math.BigInteger;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import it.unipi.monstertamers.encounterservice.EncounterProperties;
import it.unipi.monstertamers.encounterservice.Json;
import it.unipi.monstertamers.encounterservice.api.ApiException;
import it.unipi.monstertamers.encounterservice.client.PlayerSnapshot;
import it.unipi.monstertamers.encounterservice.client.PlayerSnapshotPort;
import it.unipi.monstertamers.encounterservice.client.PlayerSnapshotRequest;
import it.unipi.monstertamers.encounterservice.client.RemoteCallException;
import it.unipi.monstertamers.encounterservice.client.TeamSnapshot;
import it.unipi.monstertamers.encounterservice.client.TeamSnapshotPort;
import it.unipi.monstertamers.encounterservice.client.TeamSnapshotRequest;
import it.unipi.monstertamers.encounterservice.persistence.EncounterRepository;
import it.unipi.monstertamers.encounterservice.persistence.Operation;
import it.unipi.monstertamers.encounterservice.persistence.OperationRepository;
import it.unipi.monstertamers.encounterservice.persistence.Sighting;
import it.unipi.monstertamers.encounterservice.persistence.SightingRepository;
import it.unipi.monstertamers.encounterservice.rules.Tiers;

/**
 * Admission and resolution (rules sections 5.2 and 7.2 E1). A technical dependency failure rejects the admission
 * (releasing the sighting and the gameplay gate) and is never converted into a Rebuff or any other gameplay result.
 */
@Service
public class EncounterService {

	private static final Logger LOGGER = LoggerFactory.getLogger(EncounterService.class);
	private static final Set<String> REJECTION_CODES = Set.of("TEAM_INVALID", "NOT_READY", "VERSION_CONFLICT",
			"RULESET_MISMATCH", "RULESET_UNAVAILABLE", "DEPENDENCY_UNAVAILABLE");

	public record AdmitRequest(UUID sightingId, int expectedSightingVersion, UUID teamId, String expectedTeamVersion,
			String rulesVersion) {
	}

	private final OperationRepository operations;
	private final SightingRepository sightings;
	private final EncounterRepository encounters;
	private final TeamSnapshotPort teamSnapshots;
	private final PlayerSnapshotPort playerSnapshots;
	private final ResultAssembler assembler;
	private final EncounterProperties properties;
	private final TransactionTemplate transactions;

	public EncounterService(OperationRepository operations, SightingRepository sightings,
			EncounterRepository encounters, TeamSnapshotPort teamSnapshots, PlayerSnapshotPort playerSnapshots,
			ResultAssembler assembler, EncounterProperties properties, TransactionTemplate transactions) {
		this.operations = operations;
		this.sightings = sightings;
		this.encounters = encounters;
		this.teamSnapshots = teamSnapshots;
		this.playerSnapshots = playerSnapshots;
		this.assembler = assembler;
		this.properties = properties;
		this.transactions = transactions;
	}

	public OperationView admit(PlayerContext player, String key, AdmitRequest request) {
		if (!Keys.valid(key) || request == null || request.sightingId() == null || request.expectedSightingVersion() < 1
				|| request.teamId() == null || request.expectedTeamVersion() == null || request.expectedTeamVersion().isBlank()
				|| request.expectedTeamVersion().length() > 256 || request.rulesVersion() == null) {
			throw ApiException.invalid();
		}
		String digest = Json.sha256("admit|" + request.sightingId() + "|" + request.expectedSightingVersion() + "|"
				+ request.teamId() + "|" + request.expectedTeamVersion() + "|" + request.rulesVersion());

		// Replay lookup precedes mutable validation.
		var replay = operations.findByKey(player.playerId(), key);
		if (replay.isPresent()) {
			if (!replay.get().requestDigest().equals(digest)) {
				throw new ApiException(409, "KEY_CONFLICT", false);
			}
			return view(replay.get());
		}
		if (!properties.rulesVersion().equals(request.rulesVersion())) {
			throw new ApiException(409, "RULESET_MISMATCH", false);
		}

		Reservation reservation;
		try {
			reservation = reserve(player, key, digest, request);
		}
		catch (DuplicateKeyException conflict) {
			// Same key raced in (replay) or the gameplay gate is already taken by another admission.
			var raced = operations.findByKey(player.playerId(), key);
			if (raced.isPresent() && raced.get().requestDigest().equals(digest)) {
				return view(raced.get());
			}
			if (raced.isPresent()) {
				throw new ApiException(409, "KEY_CONFLICT", false);
			}
			throw new ApiException(409, "GAMEPLAY_IN_PROGRESS", false);
		}
		Operation operation = reservation.operation();
		Sighting sighting = reservation.sighting();
		UUID encounterId = operation.encounterId();
		try {
			if (!operations.markResolving(operation.operationId())) {
				return currentView(operation.operationId());
			}
			PlayerSnapshot playerSnapshot = playerSnapshots.snapshot(new PlayerSnapshotRequest(encounterId,
					player.playerId(), sighting.tier(), properties.rulesVersion()));
			TeamSnapshot teamSnapshot = teamSnapshots.snapshot(new TeamSnapshotRequest(encounterId,
					player.playerId(), request.teamId(), request.expectedTeamVersion(), properties.rulesVersion()));
			String notReady = eligibility(playerSnapshot, sighting);
			if (notReady != null) {
				return reject(operation, sighting.sightingId(), notReady);
			}
			ResultAssembler.Assembled assembled = assembler.assemble(player.playerId(), encounterId, sighting,
					teamSnapshot, playerSnapshot);
			transactions.executeWithoutResult(status -> encounters.commit(operation.operationId(), player.playerId(),
					encounterId, sighting.sightingId(), properties.rulesVersion(), properties.contentVersion(),
					properties.policyDigest(), assembled.resultDigest(), sighting.tier(), assembled.wild().id(),
					assembled.negotiation().outcome().name(), Json.write(assembled.facts())));
			return currentView(operation.operationId());
		}
		catch (RemoteCallException error) {
			return reject(operation, sighting.sightingId(), rejectionFor(error));
		}
		catch (ResultAssembler.SnapshotMismatchException | IllegalArgumentException error) {
			LOGGER.warn("Admission {} rejected: snapshot does not match approved rules/content",
					operation.operationId());
			return reject(operation, sighting.sightingId(), "RULESET_MISMATCH");
		}
		catch (DataAccessException error) {
			// The commit did not happen (or its outcome is unknown): report stored state, never invent a result.
			LOGGER.warn("Admission {} commit failed: {}", operation.operationId(), error.getClass().getSimpleName());
			return operations.findById(operation.operationId()).map(EncounterService::view)
				.orElseThrow(ApiException::dependency);
		}
	}

	private record Reservation(Operation operation, Sighting sighting) {
	}

	/** Atomically takes the gameplay gate and reserves the sighting, or fails without any side effect. */
	private Reservation reserve(PlayerContext player, String key, String digest, AdmitRequest request) {
		UUID operationId = UUID.randomUUID();
		UUID encounterId = UUID.randomUUID();
		return transactions.execute(status -> {
			operations.insert(operationId, player.playerId(), key, digest, request.sightingId(), encounterId);
			var sighting = sightings.find(request.sightingId(), player.playerId());
			if (sighting.isEmpty() || !Sighting.OPEN.equals(sighting.get().status())) {
				throw new ApiException(409, "SIGHTING_UNAVAILABLE", false);
			}
			if (sighting.get().sightingVersion() != request.expectedSightingVersion()) {
				throw new ApiException(409, "VERSION_CONFLICT", false);
			}
			if (!sightings.reserve(request.sightingId(), player.playerId(), request.expectedSightingVersion())) {
				throw new ApiException(409, "SIGHTING_UNAVAILABLE", false);
			}
			return new Reservation(operations.findById(operationId).orElseThrow(ApiException::dependency),
					sighting.get());
		});
	}

	private static String eligibility(PlayerSnapshot player, Sighting sighting) {
		if (player.tier() != sighting.tier()) {
			return "RULESET_MISMATCH";
		}
		try {
			if (Tiers.rankFor(new BigInteger(player.standing())) != player.rank()) {
				return "RULESET_MISMATCH";
			}
		}
		catch (RuntimeException error) {
			return "RULESET_MISMATCH";
		}
		return player.rank() < Tiers.minimumRank(sighting.tier()) ? "NOT_READY" : null;
	}

	private static String rejectionFor(RemoteCallException error) {
		if (REJECTION_CODES.contains(error.code()) && (error.status() == 409 || error.status() == 422
				|| error.status() == 503)) {
			return error.code();
		}
		return switch (error.status()) {
			case 409 -> "VERSION_CONFLICT";
			case 422 -> "NOT_READY";
			default -> "DEPENDENCY_UNAVAILABLE";
		};
	}

	/** Rejected admission releases the reservation and the gate; no result and no result-sequence gap. */
	private OperationView reject(Operation operation, UUID sightingId, String code) {
		transactions.executeWithoutResult(status -> {
			if (operations.reject(operation.operationId(), code)) {
				sightings.release(sightingId);
			}
		});
		return currentView(operation.operationId());
	}

	public OperationView operation(PlayerContext player, UUID operationId) {
		return operations.find(operationId, player.playerId()).map(EncounterService::view)
			.orElseThrow(ApiException::notFound);
	}

	private OperationView currentView(UUID operationId) {
		return operations.findById(operationId).map(EncounterService::view).orElseThrow(ApiException::dependency);
	}

	private static OperationView view(Operation operation) {
		return new OperationView(operation.operationId(), operation.status(), operation.encounterId(),
				operation.rejectionCode());
	}

	/**
	 * Recovery for admissions that crashed before committing a result: they are rejected as a technical timeout, which
	 * releases the sighting and gate. Nothing is recomputed or rerolled.
	 */
	public int expireStaleAdmissions() {
		int expired = 0;
		for (Operation stale : operations.findStale(properties.admissionTimeoutSeconds())) {
			try {
				reject(stale, stale.sightingId(), "DEPENDENCY_UNAVAILABLE");
				expired++;
			}
			catch (DataAccessException error) {
				LOGGER.warn("Could not expire stale admission {}", stale.operationId());
			}
		}
		return expired;
	}

}
