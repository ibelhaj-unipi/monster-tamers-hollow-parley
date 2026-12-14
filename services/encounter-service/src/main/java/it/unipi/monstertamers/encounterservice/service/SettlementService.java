package it.unipi.monstertamers.encounterservice.service;

import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import it.unipi.monstertamers.encounterservice.Json;
import it.unipi.monstertamers.encounterservice.client.CapturePort;
import it.unipi.monstertamers.encounterservice.client.CaptureCommand;
import it.unipi.monstertamers.encounterservice.client.CollectionReceipt;
import it.unipi.monstertamers.encounterservice.client.ReceiptDigests;
import it.unipi.monstertamers.encounterservice.client.RemoteCallException;
import it.unipi.monstertamers.encounterservice.client.StandingCommand;
import it.unipi.monstertamers.encounterservice.client.StandingPort;
import it.unipi.monstertamers.encounterservice.client.StandingReceipt;
import it.unipi.monstertamers.encounterservice.persistence.SettlementIntent;
import it.unipi.monstertamers.encounterservice.persistence.SettlementRepository;
import tools.jackson.core.JacksonException;

/**
 * Ordered, retryable settlement (rules section 7.2, C1-E3): PUT the immutable capture command to Collection, persist its
 * receipt, PUT the standing command that cites the receipt digest to Player, persist that receipt and mark RECONCILED.
 * A retryable PUT failure recovers via GET when the recipient already committed and the acknowledgement was lost.
 * Outages leave the intent PENDING; contradictory or conflicting answers go to REQUIRES_REVIEW instead of blind retry.
 * Settlement never alters the gameplay result or the already-released gameplay gate.
 * <p>
 * Workers claim intents with a lease_id. Receipt, defer and review updates are fenced by that claim so an expired
 * worker cannot mutate a row after another worker has reclaimed it.
 */
@Service
public class SettlementService {

	private static final Logger LOGGER = LoggerFactory.getLogger(SettlementService.class);
	private static final int LEASE_SECONDS = 60;

	public enum Result {
		RECONCILED, PENDING, REQUIRES_REVIEW
	}

	private final SettlementRepository intents;
	private final CapturePort capture;
	private final StandingPort standing;
	private final TransactionTemplate transactions;

	public SettlementService(SettlementRepository intents, CapturePort capture, StandingPort standing,
			TransactionTemplate transactions) {
		this.intents = intents;
		this.capture = capture;
		this.standing = standing;
		this.transactions = transactions;
	}

	/**
	 * Processes due intents one claim at a time so each row gets a fresh lease for its own work instead of sharing one
	 * batch-wide lease window.
	 */
	public int processDue(int limit) {
		int reconciled = 0;
		int remaining = Math.max(limit, 0);
		while (remaining-- > 0) {
			List<SettlementIntent> due = intents.claimDue(1, LEASE_SECONDS);
			if (due.isEmpty()) {
				break;
			}
			if (process(due.getFirst()) == Result.RECONCILED) {
				reconciled++;
			}
		}
		return reconciled;
	}

	/** Attempts one intent immediately (used by the worker and by tests); safe to call repeatedly. */
	public Result processOne(UUID encounterId) {
		return intents.claim(encounterId, LEASE_SECONDS).map(this::process).orElseGet(() -> intents.find(encounterId)
				.map(intent -> {
					if (SettlementIntent.RECONCILED.equals(intent.status())) {
						return Result.RECONCILED;
					}
					if (!SettlementIntent.PENDING.equals(intent.status())) {
						return Result.REQUIRES_REVIEW;
					}
					return Result.PENDING;
				}).orElse(Result.PENDING));
	}

	private Result process(SettlementIntent intent) {
		if (intent.leaseId() == null) {
			return Result.PENDING;
		}
		if (SettlementIntent.RECONCILED.equals(intent.status())) {
			return Result.RECONCILED;
		}
		if (!SettlementIntent.PENDING.equals(intent.status())) {
			return Result.REQUIRES_REVIEW;
		}
		try {
			SettlementIntent current = intent;
			if (current.collectionReceiptJson() == null) {
				current = collect(current);
			}
			reconcile(current);
			return Result.RECONCILED;
		}
		catch (StaleClaimException error) {
			LOGGER.info("Settlement claim for encounter {} is no longer active", intent.encounterId());
			return Result.PENDING;
		}
		catch (RemoteCallException error) {
			return failed(intent, error);
		}
		catch (ReviewRequiredException error) {
			if (!intents.requireReview(intent.encounterId(), intent.leaseId(), error.code)) {
				LOGGER.info("Settlement claim for encounter {} lost before review marking", intent.encounterId());
				return Result.PENDING;
			}
			LOGGER.warn("Settlement for encounter {} requires review: {}", intent.encounterId(), error.code);
			return Result.REQUIRES_REVIEW;
		}
		catch (DataAccessException | JacksonException error) {
			LOGGER.warn("Settlement for encounter {} could not be recorded; it stays pending",
					intent.encounterId());
			return Result.PENDING;
		}
	}

	/** C1 result: PUT the capture command and persist Collection's receipt plus the derived standing command. */
	private SettlementIntent collect(SettlementIntent intent) {
		CaptureCommand command = Json.MAPPER.treeToValue(Json.MAPPER.readTree(intent.captureCommandJson()),
				CaptureCommand.class);
		CollectionReceipt receipt = collectReceipt(command);
		if (!bound(command, receipt)) {
			throw new ReviewRequiredException("RECEIPT_MISMATCH");
		}
		String digest;
		try {
			digest = ReceiptDigests.collectionReceipt(receipt);
		}
		catch (RuntimeException error) {
			throw new ReviewRequiredException("RECEIPT_MISMATCH");
		}
		StandingCommand standingCommand = new StandingCommand(command.playerId(), command.encounterId(),
				command.resultSeq(), command.resultDigest(), command.rulesVersion(), command.policyDigest(),
				command.outcome(), command.tier(), command.speciesId(), receipt.receiptId(), digest);
		boolean saved = Boolean.TRUE.equals(transactions.execute(status -> intents.saveCollectionReceipt(
				intent.encounterId(), intent.leaseId(), Json.write(Json.tree(receipt)), digest,
				Json.write(Json.tree(standingCommand)))));
		if (!saved) {
			throw new StaleClaimException();
		}
		SettlementIntent savedIntent = intents.find(intent.encounterId()).orElseThrow();
		if (savedIntent.leaseId() == null || !savedIntent.leaseId().equals(intent.leaseId())) {
			throw new StaleClaimException();
		}
		return savedIntent;
	}

	/**
	 * Prefer PUT; on a retryable failure recover via GET in case Collection already committed and the ACK was lost.
	 * A definitive rejection is never recovered this way.
	 */
	private CollectionReceipt collectReceipt(CaptureCommand command) {
		try {
			return capture.put(command);
		}
		catch (RemoteCallException error) {
			if (!error.retryable()) {
				throw error;
			}
			try {
				return capture.get(command.encounterId(), command.playerId());
			}
			catch (RemoteCallException ignored) {
				throw error;
			}
		}
	}

	/** E2/E3: PUT the standing command, persist Player's receipt and mark RECONCILED. */
	private void reconcile(SettlementIntent intent) {
		if (intent.standingCommandJson() == null) {
			throw new ReviewRequiredException("MISSING_STANDING_COMMAND");
		}
		StandingCommand command = Json.MAPPER.treeToValue(Json.MAPPER.readTree(intent.standingCommandJson()),
				StandingCommand.class);
		StandingReceipt receipt = standingReceipt(command);
		if (!command.encounterId().equals(receipt.encounterId()) || !command.playerId().equals(receipt.playerId())
				|| !command.resultSeq().equals(receipt.resultSeq())
				|| !command.resultDigest().equals(receipt.resultDigest())
				|| !command.collectionReceiptId().equals(receipt.collectionReceiptId())
				|| !command.collectionReceiptDigest().equals(receipt.collectionReceiptDigest())) {
			throw new ReviewRequiredException("RECEIPT_MISMATCH");
		}
		boolean saved = Boolean.TRUE.equals(transactions.execute(status -> intents
				.saveStandingReceiptAndReconcile(intent.encounterId(), intent.leaseId(), Json.write(Json.tree(receipt)))));
		if (!saved) {
			throw new StaleClaimException();
		}
	}

	/**
	 * Prefer PUT; on a retryable failure recover via GET in case Player already committed and the ACK was lost.
	 */
	private StandingReceipt standingReceipt(StandingCommand command) {
		try {
			return standing.put(command);
		}
		catch (RemoteCallException error) {
			if (!error.retryable()) {
				throw error;
			}
			try {
				return standing.get(command.encounterId(), command.playerId());
			}
			catch (RemoteCallException ignored) {
				throw error;
			}
		}
	}

	private static boolean bound(CaptureCommand command, CollectionReceipt receipt) {
		return command.playerId().equals(receipt.playerId()) && command.encounterId().equals(receipt.encounterId())
				&& command.resultSeq().equals(receipt.resultSeq()) && command.resultDigest().equals(receipt.resultDigest())
				&& command.rulesVersion().equals(receipt.rulesVersion())
				&& command.policyDigest().equals(receipt.policyDigest()) && command.outcome().equals(receipt.outcome())
				&& command.tier() == receipt.tier() && command.speciesId().equals(receipt.speciesId())
				&& receipt.bonusEntitlement() != null;
	}

	private Result failed(SettlementIntent intent, RemoteCallException error) {
		// A recipient that definitively rejects the immutable command (bad request, unprocessable, or a conflicting
		// receipt) is never retried blindly. Everything else - outages, auth/config problems, SEQUENCE_GAP, a receipt
		// that is not available yet - leaves the intent PENDING with backoff.
		boolean definitive = error.status() == 400 || error.status() == 422
				|| (error.status() == 409 && !error.retryable());
		if (definitive) {
			if (!intents.requireReview(intent.encounterId(), intent.leaseId(), error.code())) {
				LOGGER.info("Settlement claim for encounter {} lost before review marking", intent.encounterId());
				return Result.PENDING;
			}
			LOGGER.warn("Settlement for encounter {} requires review: {}", intent.encounterId(), error.code());
			return Result.REQUIRES_REVIEW;
		}
		if (!intents.defer(intent.encounterId(), intent.leaseId(), error.code())) {
			LOGGER.info("Settlement claim for encounter {} lost before deferral", intent.encounterId());
		}
		return Result.PENDING;
	}

	private static final class ReviewRequiredException extends RuntimeException {

		private static final long serialVersionUID = 1L;
		private final String code;

		ReviewRequiredException(String code) {
			super(code);
			this.code = code;
		}

	}

	private static final class StaleClaimException extends RuntimeException {

		private static final long serialVersionUID = 1L;

	}

}
