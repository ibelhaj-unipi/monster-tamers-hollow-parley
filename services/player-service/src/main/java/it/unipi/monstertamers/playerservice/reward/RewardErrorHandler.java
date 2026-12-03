package it.unipi.monstertamers.playerservice.reward;

import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = RewardController.class)
public class RewardErrorHandler {
    @ExceptionHandler(RewardException.class)
    public ResponseEntity<ErrorResponse> rewardError(RewardException error) {
        return ResponseEntity.status(error.status()).body(new ErrorResponse(error.code(), error.code(),
                error.retryable(), UUID.randomUUID()));
    }
    public record ErrorResponse(String code, String message, boolean retryable, UUID correlationId) { }
}
