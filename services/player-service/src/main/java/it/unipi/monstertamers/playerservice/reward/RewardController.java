package it.unipi.monstertamers.playerservice.reward;

import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

@RestController
@RequestMapping("/internal/v1/encounter-standing")
public class RewardController {
    private static final JsonMapper JSON = JsonMapper.builder().disable(tools.jackson.databind.MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .withCoercionConfig(tools.jackson.databind.type.LogicalType.Textual, c -> c
                    .setCoercion(tools.jackson.databind.cfg.CoercionInputShape.Integer, tools.jackson.databind.cfg.CoercionAction.Fail)
                    .setCoercion(tools.jackson.databind.cfg.CoercionInputShape.Float, tools.jackson.databind.cfg.CoercionAction.Fail)
                    .setCoercion(tools.jackson.databind.cfg.CoercionInputShape.Boolean, tools.jackson.databind.cfg.CoercionAction.Fail))
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();
    private final RewardSettlementService service;

    public RewardController(RewardSettlementService service) { this.service = service; }

    @PutMapping(value = "/{encounterId}", consumes = "application/json")
    public ResponseEntity<StandingReceipt> settle(@PathVariable UUID encounterId, @RequestBody String body,
            @AuthenticationPrincipal Jwt jwt) {
        StandingCommand command;
        try {
            if (body.length() > 65536) throw new RewardException(400, "INVALID_REQUEST", false);
            command = JSON.readValue(body, StandingCommand.class);
        } catch (tools.jackson.core.JacksonException error) {
            throw new RewardException(400, "INVALID_REQUEST", false);
        }
        RewardSettlementService.validate(command);
        if (!encounterId.equals(command.encounterId())) throw new RewardException(400, "INVALID_REQUEST", false);
        if (!actor(jwt).equals(command.playerId())) throw new RewardException(403, "FORBIDDEN", false);
        var result = service.apply(command);
        return result.created()
                ? ResponseEntity.created(URI.create("/internal/v1/encounter-standing/" + encounterId)).body(result.receipt())
                : ResponseEntity.ok(result.receipt());
    }

    @GetMapping("/{encounterId}")
    public StandingReceipt find(@PathVariable UUID encounterId, @AuthenticationPrincipal Jwt jwt) {
        UUID playerId = actor(jwt);
        var receipt = service.find(encounterId);
        if (!playerId.equals(receipt.playerId())) throw new RewardException(404, "RESOURCE_NOT_FOUND", false);
        return receipt;
    }

    private static UUID actor(Jwt jwt) {
        Object value = jwt.getClaim("player_id");
        if (!(value instanceof String text)) throw new RewardException(403, "FORBIDDEN", false);
        try { return UUID.fromString(text); }
        catch (IllegalArgumentException error) { throw new RewardException(403, "FORBIDDEN", false); }
    }
}
