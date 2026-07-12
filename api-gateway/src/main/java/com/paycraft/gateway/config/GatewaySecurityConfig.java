package com.paycraft.gateway.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.authentication.HttpStatusServerEntryPoint;
import org.springframework.security.web.server.authorization.HttpStatusServerAccessDeniedHandler;
import org.springframework.web.server.WebFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;

import com.nimbusds.jose.jwk.source.ImmutableSecret;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.stream.Stream;

/**
 * Security configuration for the reactive API Gateway.
 * <p>
 * Spring Cloud Gateway uses WebFlux (reactive), so we configure
 * security using ServerHttpSecurity instead of HttpSecurity.
 * </p>
 */
@Configuration
@EnableWebFluxSecurity
public class GatewaySecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(GatewaySecurityConfig.class);

    @Bean
    public SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http,
                                                         Converter<Jwt, Mono<AbstractAuthenticationToken>> jwtAuthenticationConverter) {
        return http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(new HttpStatusServerEntryPoint(HttpStatus.UNAUTHORIZED))
                        .accessDeniedHandler(new HttpStatusServerAccessDeniedHandler(HttpStatus.FORBIDDEN)))
                .authorizeExchange(exchanges -> exchanges
                        .pathMatchers("/actuator/**", "/fallback/**", "/auth/**").permitAll()
                        .pathMatchers("/api/v1/audit/**").hasRole("ADMIN")
                        .anyExchange().authenticated()
                )
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter)))
                .build();
    }

    @Bean
    public ReactiveJwtDecoder reactiveJwtDecoder(@Value("${gateway.security.jwt.secret}") String secret,
                                                 @Value("${gateway.security.jwt.issuer}") String issuer,
                                                 @Value("${gateway.security.jwt.audience}") String audience) {
        SecretKey secretKey = hmacSecretKey(secret);
        NimbusReactiveJwtDecoder decoder = NimbusReactiveJwtDecoder.withSecretKey(secretKey).build();
        OAuth2TokenValidator<Jwt> audienceValidator = audienceValidator(audience);
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                new JwtIssuerValidator(issuer),
                audienceValidator
        ));
        log.info("OAuth2 resource server configured for issuer={} audience={}", issuer, audience);
        return decoder;
    }

    @Bean
    public JwtEncoder jwtEncoder(@Value("${gateway.security.jwt.secret}") String secret) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(hmacSecretKey(secret)));
    }

    @Bean
    public Converter<Jwt, Mono<AbstractAuthenticationToken>> jwtAuthenticationConverter() {
        return new JwtToAuthenticationTokenConverter();
    }

    /**
     * Custom converter to avoid Spring's generic converter type resolution issues.
     * Explicitly implements Converter interface with concrete type parameters.
     */
    private class JwtToAuthenticationTokenConverter implements Converter<Jwt, Mono<AbstractAuthenticationToken>> {
        @Override
        public Mono<AbstractAuthenticationToken> convert(Jwt jwt) {
            List<SimpleGrantedAuthority> authorities = Stream.concat(
                            claimValues(jwt, "scope").stream().map(scope -> "SCOPE_" + scope),
                            claimValues(jwt, "roles").stream().map(role -> "ROLE_" + role))
                    .map(SimpleGrantedAuthority::new)
                    .toList();

            log.info("JWT authenticated at gateway: subject={} issuer={} authorities={}",
                    jwt.getSubject(), jwt.getIssuer(), authorities);
            return Mono.just(new JwtAuthenticationToken(jwt, authorities, jwt.getSubject()));
        }
    }

    @Bean
    public WebFilter authenticationLoggingFilter() {
        return (exchange, chain) -> exchange.getPrincipal()
                .doOnNext(principal -> log.info("Gateway security context ready: path={} principal={}",
                        exchange.getRequest().getPath().value(), principal.getName()))
                .then(chain.filter(exchange));
    }

    private static SecretKey hmacSecretKey(String secret) {
        return new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    private static OAuth2TokenValidator<Jwt> audienceValidator(String audience) {
        return jwt -> {
            if (jwt.getAudience().contains(audience)) {
                return OAuth2TokenValidatorResult.success();
            }
            OAuth2Error error = new OAuth2Error("invalid_token",
                    "Required audience is missing: " + audience,
                    null);
            return OAuth2TokenValidatorResult.failure(error);
        };
    }

    private static List<String> claimValues(Jwt jwt, String claimName) {
        Object claim = jwt.getClaims().get(claimName);
        if (claim instanceof String value) {
            return List.of(value.split(" "));
        }
        if (claim instanceof Collection<?> values) {
            return values.stream().map(String::valueOf).toList();
        }
        return List.of();
    }
}
