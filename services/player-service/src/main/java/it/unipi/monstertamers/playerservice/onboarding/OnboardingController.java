package it.unipi.monstertamers.playerservice.onboarding;

import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import static it.unipi.monstertamers.playerservice.onboarding.Onboarding.*;

@RestController
public class OnboardingController {
    private final OnboardingService service;
    private final OnboardingRepository repository;
    public OnboardingController(OnboardingService service,OnboardingRepository repository){this.service=service;this.repository=repository;}
    record Start(String rulesVersion) { }
    @PostMapping(value="/api/v1/players/me/onboarding",consumes="application/json")
    public ResponseEntity<Ack> start(@AuthenticationPrincipal Jwt jwt,
            @RequestHeader(value="Idempotency-Key",required=false) String key,@RequestBody String body) {
        if(body.length()>4096)throw new OnboardingException(400,"INVALID_REQUEST",false);
        Start request;
        try {request=OnboardingJson.mapper().readValue(body,Start.class);}
        catch(tools.jackson.core.JacksonException error){throw new OnboardingException(400,"INVALID_REQUEST",false);}
        if(request==null)throw new OnboardingException(400,"INVALID_REQUEST",false);
        return ResponseEntity.accepted().body(service.start(jwt.getIssuer().toString(),jwt.getSubject(),key,request.rulesVersion()));
    }
    @GetMapping("/internal/v1/players/{playerId}/onboarding")
    public Source source(@PathVariable UUID playerId){return repository.source(playerId);}
}
