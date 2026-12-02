package it.unipi.monstertamers.collectionservice.collection;

import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import it.unipi.monstertamers.collectionservice.persistence.StarterGrantReceipt;
import it.unipi.monstertamers.collectionservice.persistence.StarterGrantReceiptRepository;

@Service
public class StarterGrantService {
	static final String RULES_VERSION = "v1.0";
	static final String STARTER_POLICY_DIGEST = "74b5c2155886f520e9dd24b5ae1dba9681386d521d46425f961a0ebfc5d7c586";

	private final StarterGrantReceiptRepository receipts;
	private final OnboardingSourceClient sourceClient;
	private final StarterGrantWriter writer;

	public StarterGrantService(StarterGrantReceiptRepository receipts, OnboardingSourceClient sourceClient,
			StarterGrantWriter writer) {
		this.receipts = receipts;
		this.sourceClient = sourceClient;
		this.writer = writer;
	}

	public GrantResult grant(UUID playerId, StarterGrantDtos.StarterRequest request) {
		var existing = receipts.findByPlayerId(playerId);
		if (existing.isPresent()) return replay(existing.get(), request);

		if (!RULES_VERSION.equals(request.rulesVersion()) || !STARTER_POLICY_DIGEST.equals(request.starterPolicyDigest())) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "Starter rules or policy do not match");
		}
		OnboardingSource source = sourceClient.read(playerId);
		if (!playerId.equals(source.playerId()) || !request.grantId().equals(source.grantId())
				|| !request.rulesVersion().equals(source.rulesVersion())
				|| !request.starterPolicyDigest().equals(source.starterPolicyDigest())
				|| !source.charterSelected() || !source.requested()) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "Player onboarding source does not authorize this grant");
		}

		try {
			return new GrantResult(StarterGrantDtos.Receipt.from(writer.create(playerId, request)), true);
		}
		catch (ResponseStatusException conflict) {
			if (conflict.getStatusCode().value() == HttpStatus.CONFLICT.value()) {
				var committed = receipts.findByPlayerId(playerId);
				if (committed.isPresent()) return replay(committed.get(), request);
			}
			throw conflict;
		}
		catch (DataIntegrityViolationException concurrentGrant) {
			return receipts.findByPlayerId(playerId).map(receipt -> replay(receipt, request))
					.orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Starter grant conflicts with existing ownership"));
		}
	}

	private GrantResult replay(StarterGrantReceipt receipt, StarterGrantDtos.StarterRequest request) {
		if (!receipt.getGrantId().equals(request.grantId())
				|| !receipt.getRulesVersion().equals(request.rulesVersion())
				|| !receipt.getStarterPolicyDigest().equals(request.starterPolicyDigest())) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "A different starter grant is already committed");
		}
		return new GrantResult(StarterGrantDtos.Receipt.from(receipt), false);
	}

	public record GrantResult(StarterGrantDtos.Receipt receipt, boolean created) { }
}
