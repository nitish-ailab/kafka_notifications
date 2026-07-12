# Senior Technical Architect interview - PayCraft Platform — Payment Microservices with Kafka Event Streaming

## 🏗️ Architecture Overview

```
┌─────────────────┐
│   API Gateway    │  (Port 8080)
│ Spring Cloud GW  │  Routes, Circuit Breaker, CORS
└────────┬────────┘
         │
    ┌────┴───────────────────────────────────────┐
    │              Eureka Service Registry              │  (Port 8761)
    └────┬──────────────────┬──────────────────┬────┘
         │                    │                    │
┌────────┴────────┐  ┌────┴─────────────┐  ┌───┴────────────┐
│ Payment Service  │  │ Notification Svc  │  │ Audit Service   │
│   (Port 8081)    │  │   (Port 8082)     │  │  (Port 8083)    │
│                  │  │                   │  │                 │
│ • REST API       │  │ • Kafka Consumer  │  │ • Kafka Consumer│
│ • Kafka Producer │  │ • Email/SMS/Push  │  │ • Compliance Log│
│ • H2/PostgreSQL  │  │ • H2 Database     │  │ • H2 Database   │
└────────┬─────────┘  └──────┬────────────┘  └────┬────────────┘
         │                  │                    │
         │     ┌───────────┴───────────┐        │
         └────►│   Apache Kafka       │◄───────┘
               │  (Port 9092)         │
               │                      │
               │  Topics:             │
               │  • payment-events     │
               │  • notification-events│
               │  • audit-events       │
               │  • payment-events.DLT │
               │  • payment-events.retry│
               └──────────────────────┘
```

## 🚀 Quick Start

### Prerequisites
- Java 17+
- Maven 3.8+
- Docker & Docker Compose

### 1. Start Infrastructure
```bash
docker-compose up -d
```
This starts:
- **Kafka** (KRaft mode, no Zookeeper) on port 9092
- **Kafka UI** on http://localhost:8090
- **Zipkin** (distributed tracing) on http://localhost:9411

### 2. Build the Project
```bash
mvn clean install -DskipTests
```

### 3. Start Services (in order)
```bash
# Senior Technical Architect interview - Terminal 1: Service Registry
cd service-registry && mvn spring-boot:run

# Senior Technical Architect interview - Terminal 2: Payment Service
cd payment-service && mvn spring-boot:run

# Senior Technical Architect interview - Terminal 3: Notification Service
cd notification-service && mvn spring-boot:run

# Senior Technical Architect interview - Terminal 4: Audit Service
cd audit-service && mvn spring-boot:run

# Senior Technical Architect interview - Terminal 5: API Gateway
cd api-gateway && mvn spring-boot:run
```

### 4. Test the Flow
```bash
# Senior Technical Architect interview - Initiate a payment
curl -X POST http://localhost:8080/api/v1/payments \
  -H "Content-Type: application/json" \
  -H "X-Idempotency-Key: test-key-001" \
  -d '{
    "payerId": "user-123",
    "payeeId": "merchant-456",
    "amount": 99.99,
    "currency": "USD",
    "paymentMethod": "CREDIT_CARD",
    "description": "Test payment"
  }'

# Senior Technical Architect interview - Process the payment (replace {paymentId} with actual ID)
curl -X POST http://localhost:8080/api/v1/payments/{paymentId}/process

# Senior Technical Architect interview - Check audit trail
curl http://localhost:8080/api/v1/audit/payment/{paymentId}
```

---

## 🎯 Interview Focus Areas

### ✅ Spring Boot Microservices
| Concept | Where It's Demonstrated |
|---------|------------------------|
| Multi-module Maven project | Root `pom.xml` with 6 modules |
| RESTful API design | `PaymentController` with proper HTTP verbs/status codes |
| Bean Validation | `PaymentRequest` with `@NotBlank`, `@DecimalMin`, etc. |
| JPA/Hibernate | `Payment` entity with indexes, optimistic locking |
| Service Registry (Eureka) | `service-registry` module |
| API Gateway (Spring Cloud Gateway) | `api-gateway` with route definitions |
| Circuit Breaker (Resilience4j) | Payment gateway circuit breaker config |
| OpenFeign (inter-service calls) | Enabled in `PaymentServiceApplication` |
| Global Exception Handling | `GlobalExceptionHandler` with `@RestControllerAdvice` |
| OpenAPI/Swagger docs | `springdoc-openapi` integration |
| Distributed Tracing | Micrometer + OpenTelemetry + Zipkin |
| Actuator endpoints | Health, metrics, Prometheus |
| Idempotency | `X-Idempotency-Key` header pattern |
| Pagination | Spring Data `Pageable` in controller/repository |

Gateway-specific learning guide: [API_GATEWAY_LEARNING.md](./API_GATEWAY_LEARNING.md)

### ✅ Apache Kafka Deep Dive
| Concept | Where It's Demonstrated |
|---------|------------------------|
| **Producer with exactly-once** | `KafkaProducerConfig` — `acks=all`, `enable.idempotence=true` |
| **AP vs CP mode** | Documented in `KafkaProducerConfig` comments |
| **Custom headers** | `PaymentEventProducer` — correlationId, eventType, schemaVersion |
| **Message key for partition affinity** | paymentId as key ensures ordering |
| **Consumer groups** | `notification-group` vs `audit-group` (pub/sub pattern) |
| **Manual offset commit** | `AckMode.MANUAL_IMMEDIATE` in both consumers |
| **Idempotent consumer** | `AuditEventConsumer` — dedup by eventId |
| **Error handling** | `DefaultErrorHandler` with FixedBackOff and ExponentialBackOff |
| **Poison pill handling** | `ErrorHandlingDeserializer` wrapping |
| **Dead Letter Topic (DLT)** | `KafkaTopicConfig` — `payment-events.DLT` |
| **Retry Topic** | `KafkaTopicConfig` — `payment-events.retry` |
| **Topic configuration** | Partitions, replication, retention, cleanup policy |
| **Isolation level** | `read_committed` for exactly-once consumer |
| **Async send with callbacks** | `CompletableFuture.whenComplete()` in producer |
| **Consumer tuning** | `max.poll.records`, `session.timeout`, `heartbeat.interval` |
| **Batching & compression** | `linger.ms`, `batch.size`, `compression.type=snappy` |
| **Schema versioning** | `schemaVersion` field in `PaymentEvent` |
| **Observation/tracing** | `setObservationEnabled(true)` on KafkaTemplate & containers |

---

## 📁 Project Structure
```
paycraft-platform/
├── common-lib/              # Shared DTOs, events, exceptions
├── payment-service/         # Core payment API + Kafka producer
├── notification-service/    # Kafka consumer → notifications
├── audit-service/           # Kafka consumer → audit trail
├── api-gateway/             # Spring Cloud Gateway
├── service-registry/        # Eureka Server
├── docker-compose.yml       # Kafka + Kafka UI + Zipkin
└── README.md
```

## 📊 Service Ports
| Service | Port |
|---------|------|
| API Gateway | 8080 |
| Payment Service | 8081 |
| Notification Service | 8082 |
| Audit Service | 8083 |
| Eureka Dashboard | 8761 |
| Kafka | 9092 |
| Kafka UI | 8090 |
| Zipkin | 9411 |
