package it.unipi.monstertamers.gateway;

import java.nio.charset.StandardCharsets;

import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

@Component
public class PrivateRouteFilter implements WebFilter, Ordered {
    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String path = exchange.getRequest().getPath().value();
        if (path.startsWith("/internal/")
            || path.equals("/internal")
            || path.equals("/auth/admin")
            || path.startsWith("/auth/admin/")
            || path.matches("^/auth/realms/[^/]+/admin(?:/.*)?$")) {
            String correlation = String.valueOf(exchange.getAttributes().getOrDefault("correlationId",
                exchange.getResponse().getHeaders().getFirst("X-Correlation-Id")));
            String body = "{\"code\":\"RESOURCE_NOT_FOUND\",\"message\":\"RESOURCE_NOT_FOUND\","
                + "\"retryable\":false,\"correlationId\":\"" + correlation + "\"}";
            exchange.getResponse().setStatusCode(HttpStatus.NOT_FOUND);
            exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
            exchange.getResponse().getHeaders().set("X-Correlation-Id", correlation);
            return exchange.getResponse().writeWith(Mono.just(
                exchange.getResponse().bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8))));
        }
        return chain.filter(exchange);
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 1;
    }
}
