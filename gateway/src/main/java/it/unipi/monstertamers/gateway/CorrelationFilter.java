package it.unipi.monstertamers.gateway;

import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

@Component
public class CorrelationFilter implements WebFilter, Ordered {
    private static final Pattern SAFE = Pattern.compile("[A-Za-z0-9._:-]{1,128}");

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String correlation = exchange.getRequest().getHeaders().getFirst("X-Correlation-Id");
        if (correlation == null || !SAFE.matcher(correlation).matches()) {
            correlation = UUID.randomUUID().toString();
        }
        final String finalCorrelation = correlation;
        exchange.getResponse().getHeaders().set("X-Correlation-Id", finalCorrelation);
        exchange.getAttributes().put("correlationId", finalCorrelation);
        ServerWebExchange changed = exchange.mutate()
            .request(request -> request.headers(headers -> {
                headers.remove("Forwarded");
                headers.remove("X-Forwarded-For");
                headers.remove("X-Forwarded-Host");
                headers.remove("X-Forwarded-Port");
                headers.remove("X-Forwarded-Proto");
                headers.remove("X-Real-IP");
                headers.remove("X-Player-Id");
                headers.remove("X-Encounter-Id");
                headers.set("X-Correlation-Id", finalCorrelation);
            }))
            .build();
        return chain.filter(changed);
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
