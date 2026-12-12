package it.unipi.monstertamers.playerservice;

import static org.assertj.core.api.Assertions.*;
import java.util.*;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import it.unipi.monstertamers.playerservice.onboarding.*;
import static it.unipi.monstertamers.playerservice.onboarding.Onboarding.*;

class OnboardingReceiptTests {
    final Intent intent=new Intent(UUID.randomUUID(),UUID.randomUUID(),RULES,POLICY);
    final Receipt good=PlayerOnboardingPersistenceTests.receipt(intent);
    @Test void verifiesExactSpeciesAndHistoricalBondOneInAnyOrder() {
        Onboarding.verify(intent,good);
        var reversed=new ArrayList<>(good.starters());Collections.reverse(reversed);
        Onboarding.verify(intent,new Receipt(good.receiptId(),intent.playerId(),intent.grantId(),RULES,POLICY,reversed,"v",Instant.now()));
        assertThatThrownBy(()->good.starters().clear()).isInstanceOf(UnsupportedOperationException.class);
    }
    @Test void rejectsAllMismatchedBindingsAndAbsentMetadata() {
        for(Receipt bad:List.of(
                new Receipt(null,intent.playerId(),intent.grantId(),RULES,POLICY,good.starters(),"v",Instant.now()),
                new Receipt(good.receiptId(),UUID.randomUUID(),intent.grantId(),RULES,POLICY,good.starters(),"v",Instant.now()),
                new Receipt(good.receiptId(),intent.playerId(),UUID.randomUUID(),RULES,POLICY,good.starters(),"v",Instant.now()),
                new Receipt(good.receiptId(),intent.playerId(),intent.grantId(),"v2",POLICY,good.starters(),"v",Instant.now()),
                new Receipt(good.receiptId(),intent.playerId(),intent.grantId(),RULES,"0".repeat(64),good.starters(),"v",Instant.now()),
                new Receipt(good.receiptId(),intent.playerId(),intent.grantId(),RULES,POLICY,good.starters(),"",Instant.now()),
                new Receipt(good.receiptId(),intent.playerId(),intent.grantId(),RULES,POLICY,good.starters(),"v",null)))
            assertThatThrownBy(()->Onboarding.verify(intent,bad)).isInstanceOf(OnboardingException.class);
        assertThatThrownBy(()->Onboarding.verify(intent,null)).isInstanceOf(OnboardingException.class);
    }
    @Test void rejectsChosenExtraMissingDuplicateSpeciesAndGrownBonds() {
        for(List<Starter> starters:List.of(List.of(new Starter("Cragmaw",1),new Starter("Quillwick",1),new Starter("Glimmoth",1)),
                List.of(new Starter("Mossgrum",1),new Starter("Mossgrum",1),new Starter("Glimmoth",1)),
                List.of(new Starter("Mossgrum",2),new Starter("Quillwick",1),new Starter("Glimmoth",1)),
                good.starters().subList(0,2),List.of(new Starter("Mossgrum",1),new Starter("Quillwick",1),new Starter("Glimmoth",1),new Starter("Cragmaw",1))))
            assertThatThrownBy(()->Onboarding.verify(intent,new Receipt(good.receiptId(),intent.playerId(),intent.grantId(),RULES,POLICY,starters,"v",Instant.now())))
                .isInstanceOf(OnboardingException.class);
    }
    @Test void policyDigestHasIndependentCanonicalVector() throws Exception {
        String canonical="[\"v1.0\",\"Mossgrum\",\"1\",\"Quillwick\",\"1\",\"Glimmoth\",\"1\"]";
        assertThat(HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(java.nio.charset.StandardCharsets.UTF_8))))
                .isEqualTo(POLICY);
    }
}
