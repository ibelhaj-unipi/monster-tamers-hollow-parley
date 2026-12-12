package it.unipi.monstertamers.playerservice;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.net.URI;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import it.unipi.monstertamers.playerservice.reward.*;
import it.unipi.monstertamers.playerservice.reward.CollectionReceipt.BonusEntitlement;

class PlayerRewardServiceTests {
    private StandingReceiptRepository repository;
    private CollectionReceiptClient collection;
    private RewardSettlementService service;
    private static final String RULES="hollow-parley-v1";
    private static final String POLICY="b".repeat(64);
    @BeforeEach void setup() {
        repository=mock(StandingReceiptRepository.class);collection=mock(CollectionReceiptClient.class);
        service=new RewardSettlementService(repository,collection,new RewardSettings(RULES,POLICY,"internal","encounter","service-sub",URI.create("https://collection.example"),Path.of("/unused"),null));
    }
    private static CollectionReceipt receipt(String outcome, String decision, Integer before, Integer after, String kind, String amount) {
        return new CollectionReceipt(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),"1","a".repeat(64),RULES,POLICY,outcome,2,UUID.randomUUID(),decision,before,after,new BonusEntitlement(UUID.randomUUID(),kind,amount),"collection-1","2026-11-10T00:00:00Z");
    }
    private static StandingCommand command(CollectionReceipt r) {
        return new StandingCommand(r.playerId(),r.encounterId(),r.resultSeq(),r.resultDigest(),r.rulesVersion(),r.policyDigest(),r.outcome(),r.tier(),r.speciesId(),r.receiptId(),RewardDigests.collectionReceipt(r));
    }
    @Test void collectionActualDecisionControlsTheSingleBonus() {
        for(var r: java.util.List.of(
                receipt("ACCORD","NEW_SPECIES",null,1,"NONE","0"),
                receipt("ACCORD","DUPLICATE_BOND_INCREASE",4,5,"NONE","0"),
                receipt("FLAWLESS_ACCORD","MAX_BOND_DUPLICATE",5,5,"MAX_BOND_DUPLICATE","5"),
                receipt("TRUCE","NO_CAPTURE",null,null,"NONE","0"),
                receipt("REBUFF","NO_CAPTURE",null,null,"NONE","0"))) {
            var c=command(r);when(repository.find(c.encounterId())).thenReturn(Optional.empty());
            when(collection.fetch(c.encounterId())).thenReturn(r);service.apply(c);
            verify(repository).settle(c,Integer.parseInt(r.bonusEntitlement().standingAmount()),r.bonusEntitlement().entitlementId());
        }
    }
    @Test void invalidCaptureOrEntitlementNeverReachesMutation() {
        for(var r: java.util.List.of(
                receipt("ACCORD","DUPLICATE_BOND_INCREASE",4,5,"MAX_BOND_DUPLICATE","5"),
                receipt("ACCORD","MAX_BOND_DUPLICATE",4,5,"MAX_BOND_DUPLICATE","5"),
                receipt("ACCORD","MAX_BOND_DUPLICATE",5,5,"NONE","0"),
                receipt("TRUCE","MAX_BOND_DUPLICATE",5,5,"MAX_BOND_DUPLICATE","5"),
                receipt("REBUFF","NO_CAPTURE",null,null,"NONE","5"),
                receipt("ACCORD","NEW_SPECIES",null,5,"NONE","0"),
                receipt("ACCORD","DUPLICATE_BOND_INCREASE",0,1,"NONE","0"))) {
            var c=command(r);when(repository.find(c.encounterId())).thenReturn(Optional.empty());when(collection.fetch(c.encounterId())).thenReturn(r);
            assertThatThrownBy(() -> service.apply(c)).isInstanceOfSatisfying(RewardException.class,e->assertThat(e.code()).isEqualTo("KEY_CONFLICT"));
        }
        verify(repository,never()).settle(any(),anyInt(),any());
    }
    @Test void missingCollectionReceiptCannotAuthorizeEitherReward() {
        var r=receipt("ACCORD","MAX_BOND_DUPLICATE",5,5,"MAX_BOND_DUPLICATE","5");var c=command(r);
        when(repository.find(c.encounterId())).thenReturn(Optional.empty());
        when(collection.fetch(c.encounterId())).thenThrow(new RewardException(503,"DEPENDENCY_UNAVAILABLE",true));
        assertThatThrownBy(()->service.apply(c)).isInstanceOfSatisfying(RewardException.class,e->assertThat(e.retryable()).isTrue());
        verify(repository,never()).settle(any(),anyInt(),any());
    }
    @Test void authenticatedExactReplayWorksWithoutCollectionOrCurrentPolicy() {
        var r=receipt("ACCORD","NEW_SPECIES",null,1,"NONE","0");var c=command(r);
        var stored=new StandingReceipt(UUID.randomUUID(),c.playerId(),c.encounterId(),"1",c.resultDigest(),c.collectionReceiptId(),c.collectionReceiptDigest(),r.bonusEntitlement().entitlementId(),"20","0","20","0","20",1,UUID.randomUUID(),"2026-11-10T00:00:00Z");
        when(repository.find(c.encounterId())).thenReturn(Optional.of(new StandingReceiptRepository.StoredReceipt(c,RewardDigests.command(c),stored)));
        var offline=new RewardSettlementService(repository,collection,new RewardSettings(null,null,null,null,null,null,null,null));
        assertThat(offline.apply(c)).isEqualTo(new StandingReceiptRepository.SettlementResult(false,stored));
        verifyNoInteractions(collection);verify(repository,never()).settle(any(),anyInt(),any());
        var changed=new StandingCommand(c.playerId(),c.encounterId(),c.resultSeq(),c.resultDigest(),c.rulesVersion(),c.policyDigest(),"REBUFF",c.tier(),c.speciesId(),c.collectionReceiptId(),c.collectionReceiptDigest());
        assertThatThrownBy(()->offline.apply(changed)).isInstanceOfSatisfying(RewardException.class,e->assertThat(e.code()).isEqualTo("KEY_CONFLICT"));
    }
    @Test void mismatchedReceiptIdentityAndDigestAreRejected() {
        var r=receipt("ACCORD","NEW_SPECIES",null,1,"NONE","0");var c=command(r);
        var foreign=new CollectionReceipt(r.receiptId(),UUID.randomUUID(),r.encounterId(),r.resultSeq(),r.resultDigest(),r.rulesVersion(),r.policyDigest(),r.outcome(),r.tier(),r.speciesId(),r.decision(),r.bondBefore(),r.bondAfter(),r.bonusEntitlement(),r.collectionVersion(),r.committedAt());
        when(repository.find(c.encounterId())).thenReturn(Optional.empty());when(collection.fetch(c.encounterId())).thenReturn(foreign);
        assertThatThrownBy(()->service.apply(c)).isInstanceOf(RewardException.class);
        when(collection.fetch(c.encounterId())).thenReturn(r);
        var badDigest=new StandingCommand(c.playerId(),c.encounterId(),c.resultSeq(),c.resultDigest(),c.rulesVersion(),c.policyDigest(),c.outcome(),c.tier(),c.speciesId(),c.collectionReceiptId(),"d".repeat(64));
        assertThatThrownBy(()->service.apply(badDigest)).isInstanceOf(RewardException.class);
        verify(repository,never()).settle(any(),anyInt(),any());
    }
    @Test void invalidPolicyAndWireValuesFailClosed() {
        var r=receipt("ACCORD","NEW_SPECIES",null,1,"NONE","0");var c=command(r);
        var wrongPolicy=new RewardSettlementService(repository,collection,new RewardSettings("other",POLICY,null,null,null,null,null,null));
        assertThatThrownBy(()->wrongPolicy.apply(c)).isInstanceOfSatisfying(RewardException.class,e->assertThat(e.code()).isEqualTo("RULESET_MISMATCH"));
        var absent=new RewardSettlementService(repository,collection,new RewardSettings(null,null,null,null,null,null,null,null));
        assertThatThrownBy(()->absent.apply(c)).isInstanceOfSatisfying(RewardException.class,e->assertThat(e.code()).isEqualTo("RULESET_UNAVAILABLE"));
        for(String sequence:java.util.List.of("0","01","-1","1.0")) {
            var bad=new StandingCommand(c.playerId(),c.encounterId(),sequence,c.resultDigest(),c.rulesVersion(),c.policyDigest(),c.outcome(),c.tier(),c.speciesId(),c.collectionReceiptId(),c.collectionReceiptDigest());
            assertThatThrownBy(()->service.apply(bad)).isInstanceOfSatisfying(RewardException.class,e->assertThat(e.code()).isEqualTo("INVALID_REQUEST"));
        }
        verifyNoInteractions(collection);verify(repository,never()).settle(any(),anyInt(),any());
    }
    @Test void receiptDigestNormalizesEquivalentTimestampInstants() {
        var r=receipt("ACCORD","NEW_SPECIES",null,1,"NONE","0");
        var offset=new CollectionReceipt(r.receiptId(),r.playerId(),r.encounterId(),r.resultSeq(),r.resultDigest(),r.rulesVersion(),r.policyDigest(),r.outcome(),r.tier(),r.speciesId(),r.decision(),r.bondBefore(),r.bondAfter(),r.bonusEntitlement(),r.collectionVersion(),"2026-11-10T01:00:00+01:00");
        assertThat(RewardDigests.collectionReceipt(offset)).isEqualTo(RewardDigests.collectionReceipt(r));
    }
    @Test void collectionReceiptDigestMatchesPublishedCrossLanguageVector() {
        var r = new CollectionReceipt(
                UUID.fromString("11111111-1111-1111-1111-111111111111"),
                UUID.fromString("22222222-2222-2222-2222-222222222222"),
                UUID.fromString("33333333-3333-3333-3333-333333333333"), "7", "a".repeat(64),
                RULES, POLICY, "ACCORD", 2,
                UUID.fromString("44444444-4444-4444-4444-444444444444"), "NEW_SPECIES", null, 1,
                new BonusEntitlement(UUID.fromString("55555555-5555-5555-5555-555555555555"), "NONE", "0"),
                "collection-v1", "2026-11-10T00:00:00Z");
        assertThat(RewardDigests.collectionReceipt(r))
                .isEqualTo("a5d9dd1bc8e35a0e203dc12d1f2466101836a532e915e21a72f21be3ac3bb0ee");
    }
}
