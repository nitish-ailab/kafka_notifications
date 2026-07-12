package com.paycraft.gateway.config;

import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ServerWebExchange;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

/**
 * Gateway policies kept in Java so request and response body transforms are visible in code.
 */
@Configuration
public class GatewayPolicyConfig {

    private static final Logger log = LoggerFactory.getLogger(GatewayPolicyConfig.class);

    private static final String CORRELATION_ID_HEADER = "X-Correlation-Id";

    @Bean
    public RouteLocator paycraftRoutes(RouteLocatorBuilder builder,
                                       RedisRateLimiter redisRateLimiter,
                                       KeyResolver userKeyResolver) {
        return builder.routes()
                .route("payment-create-policy-demo", route -> route
                        .path("/api/v1/payments").and().method(HttpMethod.POST)
                        .filters(filters -> commonPaymentFilters(filters, redisRateLimiter, userKeyResolver)
                                .modifyRequestBody(String.class, String.class, MediaType.APPLICATION_JSON_VALUE,
                                        (exchange, body) -> Mono.just(normalizeRequestBody(body)))
                                .modifyResponseBody(String.class, String.class,
                                        (exchange, body) -> Mono.just(enrichResponseBody(body))))
                        .uri("lb://payment-service"))
                .route("payment-service", route -> route
                        .path("/api/v1/payments/**")
                        .filters(filters -> commonPaymentFilters(filters, redisRateLimiter, userKeyResolver)
                                .modifyResponseBody(String.class, String.class,
                                        (exchange, body) -> Mono.just(enrichResponseBody(body))))
                        .uri("lb://payment-service"))
                .route("payment-legacy-path", route -> route
                        .path("/payments/**")
                        .filters(filters -> filters
                                .filter(addCorrelationId())
                                .filter(propagateJwtIdentity())
                                .rewritePath("/payments/(?<segment>.*)", "/api/v1/payments/${segment}")
                                .addRequestHeader("X-Path-Rewritten", "true"))
                        .uri("lb://payment-service"))
                .route("notification-service", route -> route
                        .path("/api/v1/notifications/**")
                        .filters(filters -> filters
                                .circuitBreaker(config -> config
                                        .setName("notificationServiceCB")
                                        .setFallbackUri("forward:/fallback/notification"))
                                .filter(addCorrelationId())
                                .filter(propagateJwtIdentity())
                                .addResponseHeader("X-Gateway-Response", "notification-policy-applied"))
                        .uri("lb://notification-service"))
                .route("audit-service", route -> route
                        .path("/api/v1/audit/**")
                        .filters(filters -> filters
                                .circuitBreaker(config -> config
                                        .setName("auditServiceCB")
                                        .setFallbackUri("forward:/fallback/audit"))
                                .filter(addCorrelationId())
                                .filter(propagateJwtIdentity())
                                .addResponseHeader("X-Gateway-Response", "audit-policy-applied"))
                        .uri("lb://audit-service"))
                .build();
    }

    /**
     * Common policies for payment APIs.
     * <p>
     * Rate limiting is Redis-backed and returns HTTP 429 when exceeded.
     * The configured bucket allows 10 requests/second with a burst of 20,
     * and each request consumes 1 token.
     * </p>
     */
    private org.springframework.cloud.gateway.route.builder.GatewayFilterSpec commonPaymentFilters(
            org.springframework.cloud.gateway.route.builder.GatewayFilterSpec filters,
            RedisRateLimiter redisRateLimiter,
            KeyResolver userKeyResolver) {
        return filters
                .requestRateLimiter(config -> {
                    config.setRateLimiter(redisRateLimiter);
                    config.setKeyResolver(userKeyResolver);
                    config.setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
                })
                .circuitBreaker(config -> config
                        .setName("paymentServiceCB")
                        .setFallbackUri("forward:/fallback/payment"))
                .retry(config -> config
                        .setRetries(3)
                        .setStatuses(HttpStatus.BAD_GATEWAY, HttpStatus.SERVICE_UNAVAILABLE)
                        .setMethods(HttpMethod.GET)
                        .setBackoff(Duration.ofMillis(100), Duration.ofMillis(500), 2, false))
                .filter(addCorrelationId())
                .filter(propagateJwtIdentity())
                .addRequestHeader("X-Gateway-Name", "api-gateway")
                .addRequestHeader("X-Policy-Header", "header-added-by-gateway")
                .addRequestParameter("gatewaySource", "api-gateway")
                .addRequestParameter("apiVersion", "v1")
                .addRequestHeader("Cookie", "gateway-session=paycraft-demo; SameSite=Lax")
                .removeRequestHeader("X-Internal-Debug");
    }

    /**
     * Redis token-bucket rate limiter for payment APIs.
     * <p>
     * Arguments are replenishRate=10 tokens/second, burstCapacity=20,
     * and requestedTokens=1 token per request.
     * </p>
     */
    @Bean
    public RedisRateLimiter redisRateLimiter() {
        log.info("Redis rate limiter configured: replenishRate=10 burstCapacity=20 requestedTokens=1");
        return new RedisRateLimiter(10, 20, 1);
    }

    /**
     * Resolves the Redis rate-limit key.
     * <p>
     * Authenticated requests are limited per JWT subject/principal name.
     * Unauthenticated requests fall back to client IP, then {@code anonymous}.
     * </p>
     */
    @Bean
    public KeyResolver userKeyResolver() {
        return exchange -> exchange.getPrincipal()
                .map(principal -> {
                    log.info("Rate limit key resolved from authenticated principal={}", principal.getName());
                    return principal.getName();
                })
                .switchIfEmpty(Mono.fromSupplier(() -> {
                    String fallbackKey = exchange.getRequest().getRemoteAddress() == null
                            ? "anonymous"
                            : exchange.getRequest().getRemoteAddress().getAddress().getHostAddress();
                    log.info("Rate limit key resolved from client address={}", fallbackKey);
                    return fallbackKey;
                }));
    }

    private GatewayFilter addCorrelationId() {
        return (exchange, chain) -> {
            String correlationId = Optional.ofNullable(exchange.getRequest().getHeaders().getFirst(CORRELATION_ID_HEADER))
                    .filter(value -> !value.isBlank())
                    .orElse(UUID.randomUUID().toString());
            log.info("Gateway correlation policy: path={} correlationId={}",
                    exchange.getRequest().getPath().value(), correlationId);
            ServerWebExchange correlatedExchange = exchange.mutate()
                    .request(request -> request.header(CORRELATION_ID_HEADER, correlationId))
                    .build();
            correlatedExchange.getResponse().getHeaders().add(CORRELATION_ID_HEADER, correlationId);
            return chain.filter(correlatedExchange);
        };
    }

    private GatewayFilter propagateJwtIdentity() {
        return (exchange, chain) -> exchange.getPrincipal()
                .cast(Authentication.class)
                .map(authentication -> {
                    Object principal = authentication.getPrincipal();
                    String subject = authentication.getName();
                    String scopes = authentication.getAuthorities().toString();
                    log.info("Gateway identity propagation: subject={} authorities={}", subject, scopes);
                    return exchange.mutate()
                            .request(request -> {
                                request.header("X-Authenticated-User", subject);
                                request.header("X-Authenticated-Authorities", scopes);
                                if (principal instanceof Jwt jwt) {
                                    request.header("X-Token-Issuer", String.valueOf(jwt.getIssuer()));
                                    request.header("X-Token-Audience", String.join(",", jwt.getAudience()));
                                }
                            })
                            .build();
                })
                .defaultIfEmpty(exchange)
                .flatMap(chain::filter);
    }

    private String normalizeRequestBody(String body) {
        if (body == null || body.isBlank()) {
            log.info("Request body transformation: empty body changed to empty JSON object");
            return "{}";
        }
        if (!body.contains("\"gatewayProcessed\"") && body.trim().endsWith("}")) {
            log.info("Request body transformation: added gatewayProcessed=true");
            return body.substring(0, body.lastIndexOf('}')) + ",\"gatewayProcessed\":true}";
        }
        log.info("Request body transformation: no change needed");
        return body;
    }

    private String enrichResponseBody(String body) {
        if (body == null || body.isBlank() || !body.trim().endsWith("}")) {
            log.info("Response body transformation: skipped because body is empty or non-JSON-object");
            return body;
        }
        log.info("Response body transformation: added servedBy=api-gateway");
        return body.substring(0, body.lastIndexOf('}')) + ",\"servedBy\":\"api-gateway\"}";
    }
}
