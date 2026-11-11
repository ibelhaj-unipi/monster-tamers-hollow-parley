package it.unipi.monstertamers.playerservice.reward;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import it.unipi.monstertamers.playerservice.reward.StandingReceiptRepository.SettlementResult;

@Service
public class RewardSettlementService {
    private static final Set<String> OUTCOMES = Set.of("FLAWLESS_ACCORD", "ACCORD", "TRUCE", "REBUFF");
    private final StandingReceiptRepository receipts;
    private final CollectionReceiptClient collection;
    private final RewardSettings settings;

    public RewardSettlementService(StandingReceiptRepository receipts, CollectionReceiptClient collection, RewardSettings settings) {
        this.receipts = receipts;
        this.collection = collection;
        this.settings = settings;
    }

    public SettlementResult apply(StandingCommand command) {
        validate(command);
        var existing = receipts.find(command.encounterId());
        if (existing.isPresent()) {
            if (!existing.get().command().equals(command)
                    || !existing.get().requestDigest().equals(RewardDigests.command(command))) {
                throw conflict();
            }
            return new SettlementResult(false, existing.get().receipt());
        }
        if (blank(settings.rulesVersion()) || !hex(settings.policyDigest())) {
            throw new RewardException(503, "RULESET_UNAVAILABLE", true);
        }
        if (!settings.rulesVersion().equals(command.rulesVersion()) || !settings.policyDigest().equals(command.policyDigest())) {
            throw new RewardException(409, "RULESET_MISMATCH", false);
        }
        var receipt = collection.fetch(command.encounterId());
        int bonus = verify(command, receipt);
        return receipts.settle(command, bonus, receipt.bonusEntitlement().entitlementId());
    }

    public StandingReceipt find(UUID encounterId) {
        return receipts.find(encounterId).map(StandingReceiptRepository.StoredReceipt::receipt)
                .orElseThrow(() -> new RewardException(404, "RESOURCE_NOT_FOUND", false));
    }

    public static void validate(StandingCommand c) {
        if (c == null || c.playerId() == null || c.encounterId() == null || c.speciesId() == null
                || c.collectionReceiptId() == null || c.resultSeq() == null || !c.resultSeq().matches("[1-9][0-9]*")
                || !hex(c.resultDigest()) || !hex(c.policyDigest()) || !hex(c.collectionReceiptDigest())
                || blank(c.rulesVersion()) || c.rulesVersion().length() > 256
                || c.outcome() == null || !OUTCOMES.contains(c.outcome()) || c.tier() < 1 || c.tier() > 3) {
            throw new RewardException(400, "INVALID_REQUEST", false);
        }
    }

    private int verify(StandingCommand c, CollectionReceipt r) {
        if (r == null || !Objects.equals(c.collectionReceiptId(), r.receiptId())
                || !Objects.equals(c.playerId(), r.playerId()) || !Objects.equals(c.encounterId(), r.encounterId())
                || !Objects.equals(c.resultSeq(), r.resultSeq()) || !Objects.equals(c.resultDigest(), r.resultDigest())
                || !Objects.equals(c.rulesVersion(), r.rulesVersion()) || !Objects.equals(c.policyDigest(), r.policyDigest())
                || !Objects.equals(c.outcome(), r.outcome()) || c.tier() != r.tier()
                || !Objects.equals(c.speciesId(), r.speciesId()) || r.bonusEntitlement() == null
                || r.bonusEntitlement().entitlementId() == null || blank(r.collectionVersion()) || r.collectionVersion().length() > 256
                || blank(r.committedAt()) || !validInstant(r.committedAt())
                || !c.collectionReceiptDigest().equals(RewardDigests.collectionReceipt(r))) {
            throw conflict();
        }
        boolean capture = c.outcome().equals("ACCORD") || c.outcome().equals("FLAWLESS_ACCORD");
        String decision = r.decision();
        boolean validDecision;
        int bonus = 0;
        if (!capture) {
            validDecision = "NO_CAPTURE".equals(decision) && r.bondBefore() == null && r.bondAfter() == null;
        } else if ("NEW_SPECIES".equals(decision)) {
            validDecision = r.bondBefore() == null && Objects.equals(r.bondAfter(), 1);
        } else if ("DUPLICATE_BOND_INCREASE".equals(decision)) {
            validDecision = r.bondBefore() != null && r.bondBefore() >= 1 && r.bondBefore() <= 4
                    && Objects.equals(r.bondAfter(), r.bondBefore() + 1);
        } else {
            validDecision = "MAX_BOND_DUPLICATE".equals(decision)
                    && Objects.equals(r.bondBefore(), 5) && Objects.equals(r.bondAfter(), 5);
            bonus = 5;
        }
        var entitlement = r.bonusEntitlement();
        if (!validDecision || !(bonus == 5 ? "MAX_BOND_DUPLICATE" : "NONE").equals(entitlement.kind())
                || !Integer.toString(bonus).equals(entitlement.standingAmount())) {
            throw conflict();
        }
        return bonus;
    }

    private static boolean validInstant(String value) {
        try { Instant.parse(value); return true; }
        catch (DateTimeParseException error) { return false; }
    }
    private static boolean blank(String value) { return value == null || value.isBlank(); }
    private static boolean hex(String value) { return value != null && value.matches("[0-9a-f]{64}"); }
    private static RewardException conflict() { return new RewardException(409, "KEY_CONFLICT", false); }
}
