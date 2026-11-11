package it.unipi.monstertamers.playerservice.onboarding;

import org.springframework.stereotype.Service;
import it.unipi.monstertamers.playerservice.player.persistence.PlayerRepository;
import static it.unipi.monstertamers.playerservice.onboarding.Onboarding.*;

@Service
public class OnboardingService {
    private final PlayerRepository players;
    private final OnboardingRepository onboarding;
    private final CollectionStarterClient collection;
    public OnboardingService(PlayerRepository players,OnboardingRepository onboarding,CollectionStarterClient collection) {
        this.players=players;this.onboarding=onboarding;this.collection=collection;
    }
    public Ack start(String issuer,String subject,String key,String rules) {
        if(key==null || !key.matches("[A-Za-z0-9._:-]{1,128}") || rules==null || rules.isBlank() || rules.length()>256)
            throw new OnboardingException(400,"INVALID_REQUEST",false);
        var player=players.findByOidcIdentity(issuer,subject)
                .orElseThrow(() -> new OnboardingException(404,"RESOURCE_NOT_FOUND",false));
        return onboarding.start(player.playerId(),key,rules);
    }
    public boolean retryOne() {
        var intents=onboarding.claim();
        if(intents.isEmpty())return false;
        var intent=intents.getFirst();
        try { onboarding.complete(intent,collection.grant(intent)); }
        catch(OnboardingException error) { onboarding.defer(intent); }
        return true;
    }
}
