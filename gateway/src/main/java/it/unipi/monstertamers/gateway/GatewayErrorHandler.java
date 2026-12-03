package it.unipi.monstertamers.gateway;

import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebExceptionHandler;
import reactor.core.publisher.Mono;

@Component
@Order(-2)
public class GatewayErrorHandler implements WebExceptionHandler {
    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable error) {
        HttpStatus status = error instanceof ResponseStatusException response
            ? HttpStatus.resolve(response.getStatusCode().value())
            : HttpStatus.resolve(500);
        if (status == null) status = HttpStatus.INTERNAL_SERVER_ERROR;
        if (status == HttpStatus.NOT_FOUND) status = HttpStatus.NOT_FOUND;
        if (status.is5xxServerError()) status = HttpStatus.SERVICE_UNAVAILABLE;

        String code = status == HttpStatus.UNAUTHORIZED ? "UNAUTHENTICATED"
            : status == HttpStatus.FORBIDDEN ? "FORBIDDEN"
            : status == HttpStatus.NOT_FOUND ? "RESOURCE_NOT_FOUND"
            : status == HttpStatus.SERVICE_UNAVAILABLE ? "DEPENDENCY_UNAVAILABLE"
            : "GATEWAY_ERROR";
        String correlation = String.valueOf(exchange.getAttributes().getOrDefault("correlationId",
            exchange.getResponse().getHeaders().getFirst("X-Correlation-Id")));
        String body = "{\"code\":\"" + code + "\",\"message\":\"" + code
            + "\",\"retryable\":" + status.is5xxServerError()
            + ",\"correlationId\":\"" + correlation + "\"}";

        exchange.getResponse().setStatusCode(status);
        exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
        exchange.getResponse().getHeaders().set("X-Correlation-Id", correlation);
        return exchange.getResponse().writeWith(Mono.just(
            exchange.getResponse().bufferFactory().wrap(body.getBytes(java.nio.charset.StandardCharsets.UTF_8))));
    }
}
