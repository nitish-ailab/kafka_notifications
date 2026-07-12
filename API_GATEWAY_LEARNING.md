# Senior Technical Architect interview - Spring Cloud Gateway Learning Guide

This guide explains only the API Gateway parts of PayCraft. The gateway is the first service clients call, and it centralizes routing, edge security, policy enforcement, transformations, rate limiting, and resilience before traffic reaches downstream services.

## Where Gateway Code Lives

| Concern | File |
|---------|------|
| Gateway application bootstrap | `api-gateway/src/main/java/com/paycraft/gateway/ApiGatewayApplication.java` |
| Routes and gateway policies | `api-gateway/src/main/java/com/paycraft/gateway/config/GatewayPolicyConfig.java` |
| Reactive security setup | `api-gateway/src/main/java/com/paycraft/gateway/config/GatewaySecurityConfig.java` |
| Local demo JWT issuer | `api-gateway/src/main/java/com/paycraft/gateway/controller/DemoAuthController.java` |
| Fallback responses | `api-gateway/src/main/java/com/paycraft/gateway/controller/GatewayFallbackController.java` |
| Gateway properties | `api-gateway/src/main/resources/application.yml` |
| Gateway dependencies | `api-gateway/pom.xml` |

## Gateway Responsibilities

| Feature | What It Teaches | Implementation |
|---------|-----------------|----------------|
| Routing | Send external requests to internal services through Eureka | `lb://payment-service`, `lb://notification-service`, `lb://audit-service` |
| Authentication | Validate OAuth2 bearer JWTs at the edge | `Authorization: Bearer <jwt>` |
| Authorization | Enforce route-specific access rules | `/api/v1/audit/**` requires `ROLE_ADMIN` |
| Rate limiting | Protect downstream services from too much traffic | Redis token bucket limiter |
| Header transformation | Add, remove, and forward headers | `X-Gateway-Name`, `X-Policy-Header`, `X-Authenticated-User` |
| Cookie transformation | Add a gateway-controlled cookie header | `gateway-session=paycraft-demo` |
| Request body transformation | Modify JSON request payloads before routing | Adds `gatewayProcessed: true` |
| Response body transformation | Modify JSON responses before returning to clients | Adds `servedBy: api-gateway` |
| Path transformation | Support legacy or alternate external URLs | `/payments/**` rewrites to `/api/v1/payments/**` |
| Query parameter transformation | Add gateway-owned query parameters | `gatewaySource=api-gateway`, `apiVersion=v1` |
| Resilience | Fail gracefully when downstream services are unavailable | Circuit breaker, retry, fallback endpoints |

## Routing Through Eureka

Gateway routes use service discovery instead of hardcoded service URLs:

```java
.uri("lb://payment-service")
```

`lb://` tells Spring Cloud Gateway to resolve service instances from Eureka and load balance across available instances. This keeps clients unaware of service ports, hostnames, and instance counts.

| External Path | Downstream Service |
|---------------|--------------------|
| `/api/v1/payments/**` | `payment-service` |
| `/api/v1/notifications/**` | `notification-service` |
| `/api/v1/audit/**` | `audit-service` |
| `/payments/**` | Rewritten to payment service API path |

## Authentication

The gateway now uses Spring Security's OAuth2 Resource Server support. Clients authenticate with:

```text
Authorization: Bearer <jwt>
```

If the token is missing, expired, badly signed, or has the wrong issuer/audience, the gateway returns `401 Unauthorized`.

For local learning, the project includes `DemoAuthController`, which issues HMAC-signed demo JWTs:

```powershell
curl -X POST "http://localhost:8080/auth/token?subject=user-123&roles=USER&scope=payments:read%20payments:write"
```

The response contains:

```json
{
  "token_type": "Bearer",
  "access_token": "eyJ...",
  "expires_in": 1800,
  "subject": "user-123",
  "roles": ["USER"],
  "scope": "payments:read payments:write"
}
```

Use the returned `access_token` in downstream calls:

```powershell
curl http://localhost:8080/api/v1/payments `
  -H "Authorization: Bearer <access_token>"
```

The useful log lines to watch:

```text
OAuth2 resource server configured for issuer=paycraft-local-auth audience=paycraft-api
Demo JWT issued: subject=user-123 roles=[USER] scope=payments:read payments:write issuer=paycraft-local-auth audience=paycraft-api
JWT authenticated at gateway: subject=user-123 issuer=paycraft-local-auth authorities=[SCOPE_payments:read, SCOPE_payments:write, ROLE_USER]
Gateway identity propagation: subject=user-123 authorities=[SCOPE_payments:read, SCOPE_payments:write, ROLE_USER]
```

### JWT vs OAuth2 In This Project

JWT is the token format. It carries claims such as subject, issuer, audience, roles, scopes, issue time, and expiry.

OAuth2 is the authorization framework. In this project, the gateway is an OAuth2 Resource Server: it protects APIs and validates bearer access tokens before requests reach the microservices.

For local learning, `/auth/token` acts as a tiny demo Authorization Server. In production, that responsibility belongs to a real identity provider such as Keycloak, Auth0, Okta, or Microsoft Entra ID.

The local JWT settings are in `api-gateway/src/main/resources/application.yml`:

```yaml
gateway:
  security:
    jwt:
      issuer: paycraft-local-auth
      audience: paycraft-api
      secret: paycraft-local-development-secret-must-be-at-least-32-bytes
```

The gateway validates:

- Signature: token must be signed with the configured secret.
- Issuer: token `iss` must be `paycraft-local-auth`.
- Audience: token `aud` must contain `paycraft-api`.
- Expiry: token must not be expired.

## Authorization

The audit service is protected with a role check:

```text
/api/v1/audit/** requires ROLE_ADMIN
```

If the user is authenticated but not authorized, the gateway returns `403 Forbidden`.

Create an ADMIN token:

```powershell
curl -X POST "http://localhost:8080/auth/token?subject=admin-1&roles=ADMIN&scope=audit:read%20payments:read"
```

Use it:

```powershell
curl http://localhost:8080/api/v1/audit/payment/payment-123 `
  -H "Authorization: Bearer <admin_access_token>"
```

The role mapping happens in `GatewaySecurityConfig`: JWT `roles` become Spring Security authorities with a `ROLE_` prefix, so `ADMIN` becomes `ROLE_ADMIN`.

## Rate Limiting

The payment route uses Redis-backed rate limiting:

```java
new RedisRateLimiter(10, 20, 1)
```

| Setting | Value | Meaning |
|---------|-------|---------|
| Replenish rate | `10` | Tokens added per second |
| Burst capacity | `20` | Maximum short burst |
| Requested tokens | `1` | Cost per request |

The limiter key is the authenticated JWT subject, then client IP address, then `anonymous` as a fallback. Redis must be running on `localhost:6379`.

Useful log line:

```text
Rate limit key resolved from authenticated principal=user-123
```

## Header Transformation

The gateway demonstrates request header changes:

| Header | Purpose |
|--------|---------|
| `X-Gateway-Name: api-gateway` | Shows the request passed through the gateway |
| `X-Policy-Header: header-added-by-gateway` | Demonstrates static header injection |
| `X-Authenticated-User` | Propagates JWT subject downstream |
| `X-Authenticated-Authorities` | Propagates mapped JWT scopes and roles downstream |
| `X-Token-Issuer` | Propagates validated JWT issuer downstream |
| `X-Token-Audience` | Propagates validated JWT audience downstream |
| `X-Correlation-Id` | Propagates or creates a traceable request ID |
| `X-Internal-Debug` | Removed before forwarding |

It also adds response headers such as `X-Correlation-Id` and `X-Gateway-Response`.

## Cookie Transformation

The payment route adds:

```http
Cookie: gateway-session=paycraft-demo; SameSite=Lax
```

This demonstrates that the gateway can alter cookie data before forwarding. In real systems, cookie handling should be deliberate because cookies may contain authentication or user-tracking data.

## Request Body Transformation

For `POST /api/v1/payments`, the gateway modifies the JSON request body and adds:

```json
"gatewayProcessed": true
```

This is implemented with `modifyRequestBody`. It is scoped only to payment creation because GET requests and many POST action endpoints do not need request-body rewriting.

Body transformation is useful for adding metadata, normalizing legacy client payloads, masking fields, or translating old contract versions into newer internal contracts. Use it carefully because body rewriting can add memory and latency overhead.

## Response Body Transformation

Payment responses are enriched with:

```json
"servedBy": "api-gateway"
```

This is implemented with `modifyResponseBody`. Response transformation is useful for adding gateway metadata, normalizing downstream response shapes, removing internal-only fields, or supporting backward-compatible external APIs.

## Path Transformation

The gateway supports:

```http
/payments/{anything}
```

and rewrites it to:

```http
/api/v1/payments/{anything}
```

This is useful when old clients still use older URLs, external API paths differ from internal service paths, or you want clean public APIs without changing service controllers.

## Query Parameter Transformation

The payment route adds:

```text
gatewaySource=api-gateway
apiVersion=v1
```

This demonstrates that a gateway can add routing metadata or policy metadata without requiring every client to send it.

## Resilience

| Pattern | Purpose |
|---------|---------|
| Circuit breaker | Stop calling a failing downstream service temporarily |
| Retry | Retry transient failures for safe GET requests |
| Fallback | Return a controlled error response instead of a raw stack trace or timeout |

| Service | Fallback |
|---------|----------|
| Payment | `/fallback/payment` |
| Notification | `/fallback/notification` |
| Audit | `/fallback/audit` |

Retries are configured only for GET requests because retrying non-idempotent operations like payment creation can accidentally duplicate business actions.

## Gateway Security Config

`GatewaySecurityConfig` uses WebFlux security and OAuth2 Resource Server support:

```java
@EnableWebFluxSecurity
```

Spring Cloud Gateway is reactive, so it uses `ServerHttpSecurity`, not servlet-style `HttpSecurity`.

Important concepts in the config:

| Code Concept | Learning Point |
|--------------|----------------|
| `oauth2ResourceServer().jwt(...)` | Gateway validates bearer JWTs before routing |
| `ReactiveJwtDecoder` | Verifies token signature and registered claims |
| `JwtIssuerValidator` | Rejects tokens from an unexpected issuer |
| Audience validator | Rejects tokens minted for another API |
| JWT authentication converter | Maps `scope` to `SCOPE_*` and `roles` to `ROLE_*` |
| `.hasRole("ADMIN")` | Protects audit routes with role-based authorization |
| `401` entry point | Missing or invalid token |
| `403` access denied handler | Valid token, insufficient role |

## How To Run A Gateway Learning Test

Start infrastructure and services:

```powershell
docker-compose up -d
mvn clean install -DskipTests
```

Start at least service registry, payment service, and API gateway.

Create a USER token:

```powershell
$tokenResponse = Invoke-RestMethod -Method Post `
  -Uri "http://localhost:8080/auth/token?subject=user-123&roles=USER&scope=payments:read%20payments:write"

$token = $tokenResponse.access_token
```

Call the gateway with the token:

```powershell
curl -X POST http://localhost:8080/api/v1/payments `
  -H "Content-Type: application/json" `
  -H "Authorization: Bearer $token" `
  -H "X-Idempotency-Key: gateway-demo-001" `
  -d '{
    "payerId": "user-123",
    "payeeId": "merchant-456",
    "amount": 99.99,
    "currency": "USD",
    "paymentMethod": "CREDIT_CARD",
    "description": "Gateway learning demo"
  }'
```

Try missing authentication:

```powershell
curl http://localhost:8080/api/v1/payments
```

Expected result: `401 Unauthorized`.

Try protected audit access without admin role:

```powershell
curl http://localhost:8080/api/v1/audit/payment/payment-123 `
  -H "Authorization: Bearer $token"
```

Expected result: `403 Forbidden`.

Create an ADMIN token and try again:

```powershell
$adminTokenResponse = Invoke-RestMethod -Method Post `
  -Uri "http://localhost:8080/auth/token?subject=admin-1&roles=ADMIN&scope=audit:read%20payments:read"

$adminToken = $adminTokenResponse.access_token

curl http://localhost:8080/api/v1/audit/payment/payment-123 `
  -H "Authorization: Bearer $adminToken"
```

## Docker-Free Learning Progress

Current learning mode: run only the API Gateway as a local Java process, without Docker.

### Progress So Far

| Step | Status | What Was Learned |
|------|--------|------------------|
| Confirm gateway process | Done | Port `8080` is owned by a Java process, so the gateway is already running. |
| Health check | Done | `GET /actuator/health` returned `200 OK` with `{"status":"UP"}`. |
| Actuator exposure | Done | The gateway exposes `health`, `info`, and `gateway` actuator endpoints from `application.yml`. |
| Security bypass for actuator | Done | `/actuator/**` is permitted without JWT by `GatewaySecurityConfig`. |
| No-Docker constraint | Known | Redis-backed rate limiting cannot be fully executed unless Redis is available locally. |

Command used:

```powershell
curl.exe -i http://localhost:8080/actuator/health
```

Observed response:

```http
HTTP/1.1 200 OK
Content-Type: application/vnd.spring-boot.actuator.v3+json

{"status":"UP"}
```

Senior architect takeaway:

- A gateway should expose health and operational metadata separately from business APIs.
- Health endpoints are normally unauthenticated or separately protected so load balancers and platforms can probe them.
- `UP` confirms the gateway application context and web server started; it does not prove downstream services are healthy unless dependency health indicators are enabled.
- In this Docker-free mode, the gateway can still teach routing, security, authorization, fallback endpoints, route inspection, correlation IDs, and transformations from code/logs.

## Best Next Learning Steps For Senior Technical Architect Interview Prep

Follow these in order. For each step, run the command, inspect the code, watch the logs, then practice the interview explanation.

### 1. Authentication Failure At The Edge

Run:

```powershell
curl.exe -i http://localhost:8080/api/v1/payments
```

Expected:

```text
401 Unauthorized
```

Code to inspect:

- `GatewaySecurityConfig`
- `SecurityWebFilterChain`
- OAuth2 resource server configuration

Learn to explain:

- The gateway rejects unauthenticated traffic before it reaches any microservice.
- This reduces duplicated authentication logic in downstream services.
- `401` means the caller is not authenticated.

### 2. Demo JWT Issuance

Run:

```powershell
$tokenResponse = Invoke-RestMethod -Method Post `
  -Uri "http://localhost:8080/auth/token?subject=user-123&roles=USER&scope=payments:read%20payments:write"

$token = $tokenResponse.access_token
```

Watch for log:

```text
Demo JWT issued: subject=user-123 roles=[USER]
```

Code to inspect:

- `DemoAuthController`
- `JwtClaimsSet`
- configured issuer, audience, roles, scopes, and expiry

Learn to explain:

- JWT is the token format.
- OAuth2 is the authorization framework around issuing and using access tokens.
- This local endpoint is only a learning substitute for a real identity provider.

### 3. JWT Validation And Identity Propagation

Run:

```powershell
curl.exe -i http://localhost:8080/api/v1/payments `
  -H "Authorization: Bearer $token"
```

Watch for logs:

```text
JWT authenticated at gateway: subject=user-123
Gateway identity propagation: subject=user-123
```

Code to inspect:

- `ReactiveJwtDecoder`
- issuer validator
- audience validator
- `propagateJwtIdentity()`

Learn to explain:

- The gateway validates signature, issuer, audience, and expiry.
- Valid identity is propagated downstream using headers.
- Downstream services should still avoid blindly trusting external headers unless the gateway boundary is controlled.

### 4. Authorization With Role-Based Access

Run with a normal user token:

```powershell
curl.exe -i http://localhost:8080/api/v1/audit/payment/payment-123 `
  -H "Authorization: Bearer $token"
```

Expected:

```text
403 Forbidden
```

Then create an admin token:

```powershell
$adminTokenResponse = Invoke-RestMethod -Method Post `
  -Uri "http://localhost:8080/auth/token?subject=admin-1&roles=ADMIN&scope=audit:read"

$adminToken = $adminTokenResponse.access_token
```

Run:

```powershell
curl.exe -i http://localhost:8080/api/v1/audit/payment/payment-123 `
  -H "Authorization: Bearer $adminToken"
```

Learn to explain:

- Authentication identifies the caller.
- Authorization decides whether the caller can access a route.
- `403` means the token is valid, but the caller lacks the required role.

### 5. Gateway Route Inspection

Run:

```powershell
curl.exe http://localhost:8080/actuator/gateway/routes
```

Code to inspect:

- `GatewayPolicyConfig`
- route IDs
- path predicates
- filters
- `lb://` service URIs

Learn to explain:

- Gateway routes are runtime policy objects.
- Predicates decide whether a route matches.
- Filters apply cross-cutting behavior before or after routing.

### 6. Correlation ID And Header Policy

Run:

```powershell
curl.exe -i http://localhost:8080/payments/123 `
  -H "Authorization: Bearer $token" `
  -H "X-Correlation-Id: learning-001"
```

Watch for log:

```text
Gateway correlation policy: path=/payments/123 correlationId=learning-001
```

Learn to explain:

- Correlation IDs connect logs across services.
- Gateways are a natural place to create or enforce request tracing headers.
- Header propagation is useful, but must be governed so clients cannot spoof trusted internal identity headers.

### 7. Path Rewrite

Run:

```powershell
curl.exe -i http://localhost:8080/payments/123 `
  -H "Authorization: Bearer $token"
```

Code to inspect:

```java
.rewritePath("/payments/(?<segment>.*)", "/api/v1/payments/${segment}")
```

Learn to explain:

- Public API paths can differ from internal service paths.
- Path rewrite helps with legacy clients and version migration.
- This avoids forcing every downstream service to support every historical URL shape.

### 8. Fallback Endpoints

Run:

```powershell
curl.exe -i http://localhost:8080/fallback/payment
curl.exe -i http://localhost:8080/fallback/notification
curl.exe -i http://localhost:8080/fallback/audit
```

Code to inspect:

- `GatewayFallbackController`

Learn to explain:

- Fallbacks provide controlled failure responses.
- They improve client experience during downstream outages.
- They should not hide outages from monitoring or alerting.

### 9. Rate Limiting From Code

Code to inspect:

```java
new RedisRateLimiter(10, 20, 1)
```

Meaning:

| Setting | Value | Meaning |
|---------|-------|---------|
| Replenish rate | `10` | 10 tokens added per second |
| Burst capacity | `20` | Up to 20 immediate requests when full |
| Requested tokens | `1` | Each request consumes 1 token |

Learn to explain:

- Redis is used so rate limits are shared across multiple gateway instances.
- The key is JWT subject, then client IP, then `anonymous`.
- Without Redis running locally, this concept is best learned from code and configuration.

### 10. Request And Response Transformation

Code to inspect:

- `modifyRequestBody`
- `normalizeRequestBody`
- `modifyResponseBody`
- `enrichResponseBody`

Learn to explain:

- Request transformation can add gateway metadata such as `gatewayProcessed`.
- Response transformation can add metadata such as `servedBy`.
- Body transformation should be used carefully because it adds memory and latency overhead.
- Heavy business logic does not belong in the gateway.

## Key Interview Points

- Gateway centralizes cross-cutting concerns so each microservice does not duplicate the same policy code.
- `lb://service-name` integrates Gateway with Eureka service discovery.
- JWT is a token format; OAuth2 is the authorization framework around issuing and using access tokens.
- In this project the gateway is the OAuth2 Resource Server, and `/auth/token` is only a local learning substitute for a real Authorization Server.
- Validate issuer, audience, signature, and expiry before trusting JWT claims.
- Convert token claims into Spring Security authorities before applying role or scope rules.
- Use request and response transformation for compatibility and edge policy, not heavy business logic.
- Retry only idempotent operations unless the operation has strong idempotency protection.
- Rate limiting should use a shared store like Redis when multiple gateway instances are running.
- Authentication identifies the caller. Authorization decides what that caller may access.
- Fallbacks improve client experience during downstream failures, but they should not hide persistent outages from monitoring.
- Gateway is not a replacement for service-level security in zero-trust or high-risk systems.
