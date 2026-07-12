package com.paycraft.gateway.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

/**
 * Local token issuer for learning JWT and OAuth2 resource-server concepts.
 * In production this responsibility belongs to an authorization server such as Keycloak, Auth0, Okta, or Entra ID.
 */
@RestController
public class DemoAuthController {

    private static final Logger log = LoggerFactory.getLogger(DemoAuthController.class);

    private final JwtEncoder jwtEncoder;

    @Value("${gateway.security.jwt.issuer}")
    private String issuer;

    @Value("${gateway.security.jwt.audience}")
    private String audience;

    public DemoAuthController(JwtEncoder jwtEncoder) {
        this.jwtEncoder = jwtEncoder;
    }

    @PostMapping("/auth/token")
    public ResponseEntity<Map<String, Object>> token(
            @RequestParam(defaultValue = "user-123") String subject,
            @RequestParam(defaultValue = "USER") List<String> roles,
            @RequestParam(defaultValue = "payments:read payments:write") String scope) {

        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .issuedAt(now)
                .expiresAt(now.plus(30, ChronoUnit.MINUTES))
                .subject(subject)
                .audience(List.of(audience))
                .claim("roles", roles)
                .claim("scope", scope)
                .build();

        String token = jwtEncoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
        log.info("Demo JWT issued: subject={} roles={} scope={} issuer={} audience={}",
                subject, roles, scope, issuer, audience);

        return ResponseEntity.ok(Map.of(
                "token_type", "Bearer",
                "access_token", token,
                "expires_in", 1800,
                "subject", subject,
                "roles", roles,
                "scope", scope
        ));
    }
}
