package com.example.githubaccessreport.web;

import com.example.githubaccessreport.config.AppProperties;
import com.example.githubaccessreport.exception.UnauthorizedException;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * If app.api-key is configured, requires callers to send it via the
 * x-api-key header for every /api/** request. If unset (e.g. local dev),
 * this is a no-op so the service stays easy to try out.
 */
@Component
@Order(1)
public class ApiKeyWebFilter implements WebFilter {

    private final String apiKey;

    public ApiKeyWebFilter(AppProperties appProperties) {
        this.apiKey = (appProperties.getApiKey() == null || appProperties.getApiKey().isBlank())
            ? null
            : appProperties.getApiKey();
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String path = exchange.getRequest().getPath().value();
        if (apiKey == null || !path.startsWith("/api/")) {
            return chain.filter(exchange);
        }

        String provided = exchange.getRequest().getHeaders().getFirst("x-api-key");
        if (!apiKey.equals(provided)) {
            return Mono.error(new UnauthorizedException("Missing or invalid x-api-key header"));
        }

        return chain.filter(exchange);
    }
}
