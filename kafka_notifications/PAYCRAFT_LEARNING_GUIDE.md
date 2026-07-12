# Senior Technical Architect interview - 📘 PayCraft Platform — Complete Learning Guide & Interview Cheat Sheet

> **Purpose:** This document captures every concept, pattern, configuration, and interview talking point implemented in the PayCraft Platform project. It is designed to help you internalize Spring Boot Microservices and Apache Kafka at a professional level — covering 70–80% of what interviewers typically ask.

---

## 📑 Table of Contents

1. [Project Overview](#1-project-overview)
2. [Architecture & Module Breakdown](#2-architecture--module-breakdown)
3. [Spring Boot Microservices — Deep Dive](#3-spring-boot-microservices--deep-dive)
4. [Apache Kafka — Deep Dive](#4-apache-kafka--deep-dive)
5. [Key Code Patterns & Snippets](#5-key-code-patterns--snippets)
6. [Infrastructure (Docker Compose)](#6-infrastructure-docker-compose)
7. [Interview Q&A — Spring Boot Microservices](#7-interview-qa--spring-boot-microservices)
8. [Interview Q&A — Apache Kafka](#8-interview-qa--apache-kafka)
9. [Common Mistakes to Avoid](#9-common-mistakes-to-avoid)
10. [Quick Reference Tables](#10-quick-reference-tables)
11. [How to Run & Test](#11-how-to-run--test)

---

## 1. Project Overview

| Attribute | Details |
|---|---|
| **Project Name** | PayCraft Platform |
| **Type** | Maven Multi-Module (6 modules) |
| **Domain** | Payment Processing System |
| **Spring Boot** | 3.2.5 |
| **Spring Cloud** | 2023.0.1 |
| **Java** | 17 |
| **Kafka Image** | `confluentinc/cp-kafka:7.6.0` (KRaft — no Zookeeper) |
| **Key Libraries** | Spring Kafka, Spring Cloud Gateway, Eureka, Resilience4j, Micrometer, OpenTelemetry, Springdoc OpenAPI, Lombok, MapStruct, Jackson |

### Why This Project?

Payment systems in the real world don't use Kafka for the actual payment transaction (that's synchronous via payment gateways). Kafka is used for **async downstream operations**:
- 📧 Sending notifications (email, SMS, push)
- 📋 Audit logging for compliance
- 📦 Archiving events for analytics
- 🔄 Triggering downstream workflows

This project mirrors that exact real-world pattern.

---

## 2. Architecture & Module Breakdown

```
┌─────────────────────┐
│    API Gateway       │  Port 8080
│  Spring Cloud GW     │  Routes, Circuit Breaker, CORS
└──────────┬──────────┘
           │
     ┌─────┴──────────────────────────────────────────┐
     │           Eureka Service Registry                     │  Port 8761
     └─────┬──────────────────┬──────────────────┬─────┘
           │                  │                  │
  ┌────────┴────────┐  ┌─────┴──────────┐  ┌────┴───────────┐
  │ Payment Service  │  │ Notification   │  │ Audit Service   │
  │   Port 8081      │  │ Service 8082   │  │   Port 8083     │
  │                  │  │                │  │                 │
  │ • REST API       │  │ • Kafka        │  │ • Kafka         │
  │ • Kafka Producer │  │   Consumer     │  │   Consumer      │
  │ • H2/PostgreSQL  │  │ • Email/SMS    │  │ • Compliance    │
  └────────┬─────────┘  └──────┬─────────┘  └────┬────────────┘
           │                   │                  │
           │     ┌─────────────┴──────────┐       │
           └────►│     Apache Kafka       │◄──────┘
                 │     Port 9092          │
                 │                        │
                 │  Topics:               │
                 │  • payment-events      │
                 │  • notification-events │
                 │  • audit-events        │
                 │  • payment-events.DLT  │
                 │  • payment-events.retry│
                 └────────────────────────┘
```

### Module Details

| Module | Port | Role | Key Classes |
|--------|------|------|-------------|
| **common-lib** | — | Shared DTOs, events, exceptions, constants | `PaymentEvent`, `PaymentEventType`, `ApiResponse`, `PaymentRequest`, `PaymentResponse`, `KafkaTopics`, custom exceptions |
| **payment-service** | 8081 | REST API + Kafka Producer | `PaymentController`, `PaymentService`, `PaymentEventProducer`, `KafkaProducerConfig`, `KafkaTopicConfig`, `Payment` entity, `PaymentMapper`, `GlobalExceptionHandler`, `SecurityConfig` |
| **notification-service** | 8082 | Kafka Consumer → Notifications | `PaymentEventConsumer`, `NotificationService`, `KafkaConsumerConfig`, `NotificationLog` entity |
| **audit-service** | 8083 | Kafka Consumer → Audit Trail | `AuditEventConsumer`, `AuditKafkaConsumerConfig`, `AuditEntry` entity, `AuditController` |
| **api-gateway** | 8080 | Spring Cloud Gateway | `GatewaySecurityConfig`, `GatewayFallbackController`, route definitions |
| **service-registry** | 8761 | Eureka Server | `ServiceRegistryApplication` with `@EnableEurekaServer` |

---

## 3. Spring Boot Microservices — Deep Dive

### 3.1 Multi-Module Maven Project

**What we did:** Created a parent POM with `<packaging>pom</packaging>` and 6 child modules.

**Why it matters:**
- Shared dependency management via `<dependencyManagement>` in parent
- Common properties (Java version, Spring Cloud BOM) defined once
- `common-lib` is a shared module — other modules depend on it
- Each service is independently deployable (has its own `spring-boot-maven-plugin`)

**Interview Talking Point:**
> "We used a Maven multi-module setup where the parent POM manages dependency versions centrally. The `common-lib` module contains shared DTOs, events, and exceptions — this prevents code duplication and ensures schema consistency across services."

### 3.2 RESTful API Design

**What we implemented in `PaymentController`:**

| Endpoint | Method | Status Code | Purpose |
|----------|--------|-------------|----------|
| `/api/v1/payments` | POST | 201 Created | Initiate payment |
| `/api/v1/payments/{id}/process` | POST | 200 OK | Process payment |
| `/api/v1/payments/{id}/refund` | POST | 200 OK | Refund payment |
| `/api/v1/payments/{id}` | GET | 200 OK | Get payment by ID |
| `/api/v1/payments?payerId=` | GET | 200 OK | Get payments (paginated) |

**Key patterns:**
- **Versioned API** (`/api/v1/`) — allows backward-compatible evolution
- **Proper HTTP status codes** — 201 for creation, 200 for queries, 404 for not found, 409 for conflicts
- **`@Valid` + Bean Validation** — request body validated before hitting service layer
- **`@RestControllerAdvice`** — centralized exception handling
- **Pagination** — `Pageable` + `@PageableDefault(size = 20, sort = "createdAt")`

**Interview Talking Point:**
> "Our REST API follows industry conventions — versioned endpoints, proper HTTP status codes, Bean Validation on request DTOs, and a standardized `ApiResponse<T>` wrapper for consistent client consumption."

### 3.3 Bean Validation

**Annotations used in `PaymentRequest`:**
- `@NotBlank` — payerId, payeeId, currency, paymentMethod
- `@DecimalMin("0.01")` — amount must be positive
- `@Digits(integer = 12, fraction = 2)` — precision control
- `@Size(max = 3)` — currency code length

**Interview Talking Point:**
> "We use Jakarta Bean Validation annotations on our request DTOs. The `@Valid` annotation on the controller parameter triggers validation, and any violations are caught by our `GlobalExceptionHandler` which returns structured error responses."

### 3.4 JPA / Hibernate

**`Payment` entity highlights:**
- `@GeneratedValue(strategy = GenerationType.UUID)` — database-generated UUIDs
- `@Version` — **Optimistic Locking** (prevents lost updates in concurrent scenarios)
- `@Index` annotations — database indexes for query performance
- `@CreationTimestamp` / `@UpdateTimestamp` — automatic audit timestamps
- `@Enumerated(EnumType.STRING)` — stores enum as readable string, not ordinal

**Interview Talking Point:**
> "We use optimistic locking with `@Version` to handle concurrent payment updates. If two requests try to update the same payment simultaneously, one will get an `OptimisticLockException`, preventing data corruption."

### 3.5 Standardized API Response

```java
public class ApiResponse<T> {
    private boolean success;
    private String message;
    private T data;
    private String errorCode;
    private Instant timestamp;
}
```

**Why:** Every response from the API follows the same structure. Clients always know where to find the data, error messages, and status.

### 3.6 Global Exception Handling

```java
@RestControllerAdvice
public class GlobalExceptionHandler {
    @ExceptionHandler(PaymentNotFoundException.class)      → 404
    @ExceptionHandler(DuplicatePaymentException.class)     → 409
    @ExceptionHandler(PaymentProcessingException.class)    → 422
    @ExceptionHandler(MethodArgumentNotValidException.class) → 400
    @ExceptionHandler(Exception.class)                     → 500
}
```

**Interview Talking Point:**
> "We use `@RestControllerAdvice` for centralized exception handling. Each custom exception maps to a specific HTTP status code. Validation errors are extracted from `BindingResult` and returned as structured messages. This ensures the API never leaks stack traces to clients."

### 3.7 Idempotency Pattern

**How it works:**
1. Client sends `X-Idempotency-Key` header with each POST request
2. Service checks if a payment with that key already exists
3. If yes → throws `DuplicatePaymentException` (409 Conflict)
4. If no → processes normally

**Why:** Prevents duplicate charges if the client retries a request (e.g., network timeout).

**Database enforcement:** `@Index(name = "idx_payment_idempotency", columnList = "idempotencyKey", unique = true)`

### 3.8 Service Registry (Eureka)

- **Server:** `service-registry` module with `@EnableEurekaServer`
- **Clients:** All services register with `eureka.client.service-url.defaultZone`
- **Instance ID:** `${spring.application.name}:${random.uuid}` — unique per instance for scaling

### 3.9 API Gateway (Spring Cloud Gateway)

- Routes defined in `application.yml` using `lb://` prefix for load-balanced routing
- **Circuit Breaker** integration with Resilience4j
- **Fallback Controller** for graceful degradation
- **CORS** configuration for cross-origin requests
- **Reactive Security** (WebFlux-based, since Gateway uses Netty)

### 3.10 Circuit Breaker (Resilience4j)

```yaml
resilience4j:
  circuitbreaker:
    instances:
      paymentGateway:
        sliding-window-size: 10
        failure-rate-threshold: 50
        wait-duration-in-open-state: 10s
        permitted-number-of-calls-in-half-open-state: 3
```

**States:** CLOSED → OPEN → HALF_OPEN → CLOSED

**Interview Talking Point:**
> "We use Resilience4j circuit breaker around the payment gateway call. If 50% of the last 10 calls fail, the circuit opens for 10 seconds. During this time, requests fail fast without hitting the downstream service. After 10 seconds, it enters half-open state and allows 3 trial calls."

### 3.11 Distributed Tracing

**Stack:** Micrometer Tracing → OpenTelemetry Bridge → Zipkin Exporter

**How it works:**
- Each request gets a `traceId` and `spanId`
- These propagate across services via HTTP headers and Kafka headers
- Zipkin UI (port 9411) visualizes the full request flow
- `@Observed` annotation on service methods creates custom spans

**Configuration:**
```yaml
management:
  tracing:
    sampling:
      probability: 1.0  # 100% in dev, 10% in production
```

### 3.12 Actuator Endpoints

**Exposed endpoints:** `health`, `info`, `metrics`, `prometheus`, `env`

**Why:** Production monitoring — health checks for load balancers, Prometheus metrics for Grafana dashboards.

### 3.13 OpenAPI / Swagger

- `springdoc-openapi` auto-generates API documentation
- `@Operation`, `@ApiResponses`, `@Tag` annotations enrich the docs
- Accessible at `/swagger-ui.html` or `/v3/api-docs`

---

## 4. Apache Kafka — Deep Dive

### 4.1 Kafka Fundamentals Recap

| Concept | Explanation |
|---------|-------------|
| **Topic** | A named stream of records (like a table in a database) |
| **Partition** | A topic is split into partitions for parallelism |
| **Offset** | A sequential ID for each record within a partition |
| **Producer** | Publishes records to topics |
| **Consumer** | Reads records from topics |
| **Consumer Group** | A set of consumers that cooperatively consume a topic |
| **Broker** | A Kafka server that stores data |
| **Replication Factor** | Number of copies of each partition across brokers |
| **ISR (In-Sync Replicas)** | Replicas that are caught up with the leader |

### 4.2 AP vs CP Mode — The Interview Gold

#### CP Mode (Consistency + Partition Tolerance) — What We Use

```java
configProps.put(ProducerConfig.ACKS_CONFIG, "all");
configProps.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
// Broker-side: min.insync.replicas=2
```

| Setting | Value | Effect |
|---------|-------|--------|
| `acks` | `all` | Leader + all ISR replicas must acknowledge |
| `enable.idempotence` | `true` | Dedup via sequence numbers (no duplicates) |
| `min.insync.replicas` | `2` (broker) | At least 2 replicas must be in-sync |
| **Result** | | **Exactly-once delivery, no data loss, higher latency** |

#### AP Mode (Availability + Partition Tolerance)

```java
configProps.put(ProducerConfig.ACKS_CONFIG, "1");
configProps.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, false);
```

| Setting | Value | Effect |
|---------|-------|--------|
| `acks` | `1` | Only leader acknowledges |
| `enable.idempotence` | `false` | No dedup (duplicates possible) |
| **Result** | | **At-most-once/at-least-once, possible data loss, lower latency** |

**Interview Talking Point:**
> "Kafka can operate in both AP and CP modes from the CAP theorem perspective. In our payment system, we use CP mode with `acks=all` and `enable.idempotence=true` because financial events cannot be lost. For high-throughput, loss-tolerant scenarios like clickstream analytics, you'd switch to AP mode with `acks=1`."

### 4.3 Producer Configuration — Deep Dive

#### `KafkaProducerConfig.java` — Every Setting Explained

| Config | Value | Why |
|--------|-------|-----|
| `ACKS_CONFIG` | `"all"` | All ISR replicas must ack → strongest durability |
| `ENABLE_IDEMPOTENCE_CONFIG` | `true` | Prevents duplicates via producer sequence numbers |
| `MAX_IN_FLIGHT_REQUESTS_PER_CONNECTION` | `5` | With idempotence, Kafka guarantees ordering even with 5 in-flight |
| `RETRIES_CONFIG` | `Integer.MAX_VALUE` | Infinite retries (bounded by delivery timeout) |
| `DELIVERY_TIMEOUT_MS_CONFIG` | `120000` (2 min) | Upper bound for total produce time including retries |
| `REQUEST_TIMEOUT_MS_CONFIG` | `30000` (30s) | Timeout for a single produce request |
| `RETRY_BACKOFF_MS_CONFIG` | `100` | Wait 100ms between retries |
| `BATCH_SIZE_CONFIG` | `16384` (16 KB) | Max batch size before sending |
| `LINGER_MS_CONFIG` | `20` | Wait up to 20ms to accumulate more messages |
| `COMPRESSION_TYPE_CONFIG` | `"snappy"` | Compress batches (snappy = fast, moderate compression) |
| `BUFFER_MEMORY_CONFIG` | `33554432` (32 MB) | Total memory for buffering unsent records |

#### Batching Explained

```
Messages arrive → Buffer (up to 32 MB)
                    ↓
              Batch (up to 16 KB)
                    ↓
         Wait (up to 20ms linger)
                    ↓
         Compress (snappy)
                    ↓
         Send to Kafka broker
```

**Interview Talking Point:**
> "We configure batching with `linger.ms=20` and `batch.size=16KB`. The producer waits up to 20ms to accumulate messages into a batch before sending. This trades a tiny bit of latency for significantly better throughput. We use snappy compression which is CPU-efficient and provides good compression ratios."

### 4.4 Message Key & Partition Affinity

```java
ProducerRecord<String, PaymentEvent> record = new ProducerRecord<>(topic, key, event);
// key = event.getPaymentId()
```

**Why paymentId as key?**
- All events for the same payment go to the **same partition**
- Within a partition, messages are **strictly ordered**
- This guarantees: `INITIATED → PROCESSING → COMPLETED` ordering per payment

**How partitioning works:**
```
partition = hash(key) % numPartitions
```

### 4.5 Custom Kafka Headers

```java
record.headers()
    .add(new RecordHeader("correlationId", value.getBytes(UTF_8)))
    .add(new RecordHeader("eventType", value.getBytes(UTF_8)))
    .add(new RecordHeader("schemaVersion", value.getBytes(UTF_8)))
    .add(new RecordHeader("source", "payment-service".getBytes(UTF_8)));
```

**Why headers?**
- Consumers can **route or filter** messages without deserializing the payload
- `correlationId` enables **distributed tracing** across services
- `schemaVersion` enables **forward/backward compatibility**
- `source` identifies which service produced the event

**Interview Talking Point:**
> "We attach custom headers to every Kafka message — correlationId for tracing, eventType for routing, schemaVersion for compatibility, and source for provenance. This is the professional approach; consumers can inspect headers without deserializing the full payload."

### 4.6 Async Send with Callbacks

```java
CompletableFuture<SendResult<String, PaymentEvent>> future = kafkaTemplate.send(record);

future.whenComplete((result, ex) -> {
    if (ex == null) {
        log.info("Event published | partition={} | offset={}",
                result.getRecordMetadata().partition(),
                result.getRecordMetadata().offset());
    } else {
        log.error("Failed to publish | error={}", ex.getMessage());
    }
});
```

**Why async?**
- The calling thread is **not blocked** waiting for Kafka acknowledgment
- Callbacks handle success/failure logging
- In production, failure callback would persist to an **outbox table** for retry

### 4.7 Consumer Groups — Pub/Sub Pattern

```
                    payment-events topic
                    ┌────────────────────┐
                    │ Partition 0        │
                    │ Partition 1        │
                    │ Partition 2        │
                    └──────┬─────────────┘
                           │
              ┌────────────┴────────────┐
              │                         │
    notification-group            audit-group
    ┌─────────────────┐     ┌─────────────────┐
    │ Consumer 1 (P0) │     │ Consumer 1 (P0) │
    │ Consumer 2 (P1) │     │ Consumer 2 (P1) │
    │ Consumer 3 (P2) │     │ Consumer 3 (P2) │
    └─────────────────┘     └─────────────────┘
    Each group gets ALL      Each group gets ALL
    messages independently   messages independently
```

**Key insight:** Different consumer groups each get their own copy of every message. This is how Kafka implements pub/sub.

**Interview Talking Point:**
> "We have two consumer groups — `notification-group` and `audit-group` — both consuming from the same `payment-events` topic. Each group independently processes all messages. This is Kafka's pub/sub pattern. Within each group, partitions are distributed among consumer instances for horizontal scaling."

### 4.8 Manual Offset Commit

```java
// Configuration
props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.MANUAL_IMMEDIATE);

// In consumer
public void consumePaymentEvent(
        ConsumerRecord<String, PaymentEvent> record,
        Acknowledgment acknowledgment) {
    try {
        // Process the message
        routeEvent(event, record);
        // Only commit AFTER successful processing
        acknowledgment.acknowledge();
    } catch (Exception ex) {
        // Don't acknowledge → message will be retried
        throw ex;
    }
}
```

**Why manual commit?**
- With auto-commit, offset is committed **before** processing completes
- If the consumer crashes mid-processing, the message is **lost**
- With manual commit, we only commit **after** successful processing
- If the consumer crashes, the message is **redelivered** (at-least-once)

### 4.9 Idempotent Consumer Pattern

```java
// In AuditEventConsumer
if (auditEntryRepository.existsByEventId(event.getEventId())) {
    log.warn("Duplicate event detected, skipping | eventId={}", event.getEventId());
    acknowledgment.acknowledge();
    return;
}
```

**Why?**
- Manual commit gives us **at-least-once** delivery
- This means a message **might be delivered twice** (e.g., consumer crashes after processing but before committing)
- The idempotent consumer check converts **at-least-once → effectively-once**

**Interview Talking Point:**
> "We implement the idempotent consumer pattern in the audit service. Before processing, we check if the eventId already exists in the database. This handles redeliveries gracefully — even if Kafka delivers a message twice, we only process it once. Combined with manual offset commit, this gives us effectively-once semantics."

### 4.10 Error Handling Strategies

#### Notification Service — Fixed Backoff

```java
new DefaultErrorHandler(
    (record, exception) -> {
        log.error("Failed after retries | topic={} | offset={}",
                record.topic(), record.offset(), exception);
    },
    new FixedBackOff(1000L, 3L)  // 1 second interval, 3 retries
);
```

**Retry pattern:** 1s → 1s → 1s → give up

#### Audit Service — Exponential Backoff

```java
ExponentialBackOff backOff = new ExponentialBackOff(1000L, 2.0);
backOff.setMaxElapsedTime(30000L); // Max 30 seconds
```

**Retry pattern:** 1s → 2s → 4s → 8s → 16s → give up (at 30s)

**When to use which?**
- **Fixed:** When failures are transient and short-lived (e.g., temporary network blip)
- **Exponential:** When failures might persist (e.g., database overload) — gives the system time to recover

### 4.11 Poison Pill Protection

```java
props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, ErrorHandlingDeserializer.class);
props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ErrorHandlingDeserializer.class);
props.put(ErrorHandlingDeserializer.KEY_DESERIALIZER_CLASS, StringDeserializer.class);
props.put(ErrorHandlingDeserializer.VALUE_DESERIALIZER_CLASS, JsonDeserializer.class);

// Don't retry deserialization errors
errorHandler.addNotRetryableExceptions(
    org.apache.kafka.common.errors.SerializationException.class
);
```

**What's a poison pill?** A malformed message that can't be deserialized. Without `ErrorHandlingDeserializer`, it would crash the consumer in an infinite loop.

**Interview Talking Point:**
> "We wrap our deserializers with `ErrorHandlingDeserializer` to handle poison pills — malformed messages that can't be deserialized. Without this, a single bad message would crash the consumer in an infinite retry loop. We also mark `SerializationException` as not-retryable since retrying won't fix a malformed message."

### 4.12 Dead Letter Topic (DLT) & Retry Topic

```java
// Topic configuration
TopicBuilder.name("payment-events.DLT")
    .partitions(1)
    .config("retention.ms", "2592000000")  // 30 days
    .build();

TopicBuilder.name("payment-events.retry")
    .partitions(3)
    .config("retention.ms", "86400000")    // 1 day
    .build();
```

**Flow:**
```
Message fails → Retry (FixedBackOff/ExponentialBackOff)
                    ↓ (still fails)
              payment-events.retry (1 day retention)
                    ↓ (still fails)
              payment-events.DLT (30 day retention)
                    ↓
              Manual investigation / reprocessing
```

### 4.13 Topic Configuration

```java
TopicBuilder.name("payment-events")
    .partitions(3)                              // 3 partitions for parallelism
    .replicas(1)                                // 1 for dev, 3 for production
    .config("min.insync.replicas", "1")         // 1 for dev, 2 for production
    .config("retention.ms", "604800000")        // 7 days
    .config("cleanup.policy", "delete")         // Delete old segments
    .build();
```

| Config | Dev Value | Prod Value | Why |
|--------|-----------|------------|-----|
| `partitions` | 3 | 3+ | Parallelism = max consumers per group |
| `replicas` | 1 | 3 | Fault tolerance across brokers |
| `min.insync.replicas` | 1 | 2 | With acks=all, ensures N replicas ack |
| `retention.ms` | 7 days | 7-30 days | How long to keep messages |
| `cleanup.policy` | delete | delete/compact | Delete old vs keep latest per key |

### 4.14 Consumer Tuning Parameters

| Config | Value | Explanation |
|--------|-------|-------------|
| `max.poll.records` | 50/100 | Max records returned per `poll()` call |
| `max.poll.interval.ms` | 300000 (5 min) | Max time between polls before consumer is considered dead |
| `session.timeout.ms` | 30000 (30s) | Time before broker considers consumer dead (no heartbeat) |
| `heartbeat.interval.ms` | 10000 (10s) | Frequency of heartbeats to broker |
| `fetch.min.bytes` | 1 | Min data to fetch (1 = fetch immediately) |
| `fetch.max.wait.ms` | 500 | Max wait if fetch.min.bytes not met |
| `isolation.level` | `read_committed` | Only read committed transactional messages |

**Rule of thumb:** `session.timeout.ms` should be ≥ 3 × `heartbeat.interval.ms`

### 4.15 Isolation Level — `read_committed`

```java
props.put(ConsumerConfig.ISOLATION_LEVEL_CONFIG, "read_committed");
```

**What it does:** Only reads messages that have been committed by the producer's transaction. Uncommitted (aborted) transactional messages are skipped.

**Why:** Essential for exactly-once semantics when using Kafka transactions.

### 4.16 Schema Versioning

```java
public class PaymentEvent {
    @Builder.Default
    private int schemaVersion = 1;
}
```

**Why:** When the event schema evolves (new fields, removed fields), consumers can check the version and handle accordingly. This enables **forward and backward compatibility**.

### 4.17 Observation & Tracing

```java
// Producer
template.setObservationEnabled(true);

// Consumer
factory.getContainerProperties().setObservationEnabled(true);
```

**What it does:** Automatically creates Micrometer spans for Kafka produce/consume operations. These spans are exported to Zipkin, allowing you to trace a request from REST API → Kafka → Consumer.

---

## 5. Key Code Patterns & Snippets

### 5.1 Event-Driven Architecture Flow

```
1. Client → POST /api/v1/payments (with X-Idempotency-Key)
2. PaymentController → PaymentService.initiatePayment()
3. PaymentService:
   a. Check idempotency
   b. Save Payment entity (status=INITIATED)
   c. Build PaymentEvent
   d. Call PaymentEventProducer.sendPaymentEvent()
4. PaymentEventProducer:
   a. Create ProducerRecord with key=paymentId
   b. Attach headers (correlationId, eventType, schemaVersion, source)
   c. Send async via KafkaTemplate
   d. Log success/failure in callback
5. Kafka:
   a. Route to partition based on hash(paymentId)
   b. Replicate to ISR
   c. Acknowledge producer
6. Notification Consumer (notification-group):
   a. Poll from assigned partitions
   b. Deserialize (with ErrorHandlingDeserializer)
   c. Extract headers
   d. Route to appropriate notification handler
   e. Persist NotificationLog
   f. Acknowledge (commit offset)
7. Audit Consumer (audit-group):
   a. Poll from assigned partitions
   b. Check idempotency (existsByEventId)
   c. Serialize raw event for compliance
   d. Persist AuditEntry with Kafka metadata
   e. Acknowledge (commit offset)
```

### 5.2 Correlation ID Propagation

```
PaymentService → generates correlationId (UUID)
    ↓
PaymentEvent.correlationId = correlationId
    ↓
Kafka Header: "correlationId" = correlationId
    ↓
Consumer extracts from header
    ↓
Logs include [correlationId] via MDC pattern
```

### 5.3 Logging Pattern

```yaml
logging:
  pattern:
    console: "%d{yyyy-MM-dd HH:mm:ss.SSS} [%thread] [%X{correlationId}] %-5level %logger{36} - %msg%n"
```

Every log line includes the `correlationId` for tracing requests across services.

---

## 6. Infrastructure (Docker Compose)

### Kafka (KRaft Mode — No Zookeeper)

```yaml
kafka:
  image: confluentinc/cp-kafka:7.6.0
  environment:
    KAFKA_PROCESS_ROLES: 'broker,controller'    # Combined mode
    KAFKA_CONTROLLER_QUORUM_VOTERS: '1@kafka:29093'
    CLUSTER_ID: 'MkU3OEVBNTcwNTJENDM2Qk'
```

**KRaft vs Zookeeper:**
- KRaft (Kafka Raft) is the **new consensus protocol** replacing Zookeeper
- Simpler deployment (no separate Zookeeper cluster)
- Better performance and scalability
- Kafka 3.5+ supports KRaft in production

**Interview Talking Point:**
> "We use Kafka in KRaft mode, which eliminates the Zookeeper dependency. KRaft uses Kafka's own Raft-based consensus protocol for metadata management. This simplifies deployment and improves performance. It's the recommended approach for Kafka 3.5+."

### Kafka UI

```yaml
kafka-ui:
  image: provectuslabs/kafka-ui:latest
  ports:
    - "8090:8080"
```

Access at `http://localhost:8090` — visual inspection of topics, partitions, consumer groups, messages.

### Zipkin

```yaml
zipkin:
  image: openzipkin/zipkin:latest
  ports:
    - "9411:9411"
```

Access at `http://localhost:9411` — distributed tracing visualization.

---

## 7. Interview Q&A — Spring Boot Microservices

### Q1: How do you handle inter-service communication?
> "We use both synchronous (OpenFeign for REST calls between services) and asynchronous (Kafka for event-driven communication). For example, when a payment is initiated, the payment-service publishes an event to Kafka, and the notification-service and audit-service consume it independently."

### Q2: How do you handle service discovery?
> "We use Netflix Eureka as our service registry. Each service registers itself on startup and discovers other services by name. The API Gateway uses `lb://` prefix for load-balanced routing to registered services."

### Q3: How do you handle failures in microservices?
> "We use Resilience4j circuit breaker pattern. If a downstream service fails beyond a threshold (50% of last 10 calls), the circuit opens and requests fail fast. After a wait period, it enters half-open state to test recovery. We also have fallback controllers in the API Gateway."

### Q4: How do you ensure data consistency across services?
> "We use the Saga pattern with event-driven choreography. Each service publishes events after local transactions. If a downstream operation fails, compensating events are published. We also use idempotency keys to prevent duplicate processing."

### Q5: How do you handle distributed tracing?
> "We use Micrometer with OpenTelemetry bridge, exporting traces to Zipkin. Each request gets a unique traceId that propagates across HTTP calls and Kafka messages. We also use correlationId in Kafka headers for business-level tracing."

### Q6: What is optimistic locking and why do you use it?
> "Optimistic locking uses a `@Version` field. When updating, JPA checks if the version matches. If another transaction modified the record, it throws `OptimisticLockException`. This is better than pessimistic locking for high-read, low-write scenarios like payments because it doesn't hold database locks."

---

## 8. Interview Q&A — Apache Kafka

### Q1: Explain exactly-once semantics in Kafka.
> "Exactly-once has two sides. **Producer-side:** We use `acks=all` with `enable.idempotence=true`. The broker assigns sequence numbers to each message, deduplicating retries. **Consumer-side:** We use `read_committed` isolation level with manual offset commit and the idempotent consumer pattern (checking eventId before processing). Together, this gives us end-to-end exactly-once."

### Q2: What is the difference between AP and CP mode in Kafka?
> "In CP mode (`acks=all`, `min.insync.replicas=2`), we prioritize consistency — no data loss, but higher latency. In AP mode (`acks=1`), we prioritize availability — lower latency, but risk of data loss if the leader crashes before replication. For financial events, we always use CP mode."

### Q3: How does Kafka ensure message ordering?
> "Kafka guarantees ordering within a partition. We use paymentId as the message key, so all events for the same payment go to the same partition via `hash(key) % numPartitions`. This ensures INITIATED → PROCESSING → COMPLETED ordering per payment. With `enable.idempotence=true`, ordering is maintained even with 5 in-flight requests."

### Q4: What is a consumer group and how does it work?
> "A consumer group is a set of consumers that cooperatively consume a topic. Kafka distributes partitions among consumers in the group — each partition is consumed by exactly one consumer. If a consumer dies, its partitions are reassigned (rebalancing). Different groups consume independently — this is how we implement pub/sub with notification-group and audit-group."

### Q5: How do you handle poison pills?
> "We wrap our deserializers with `ErrorHandlingDeserializer`. If a message can't be deserialized, it's caught gracefully instead of crashing the consumer. We also mark `SerializationException` as not-retryable — retrying won't fix a malformed message. The message is logged and can be routed to a DLT for investigation."

### Q6: What is a Dead Letter Topic?
> "A DLT is a topic where messages that failed processing after exhausting all retries are sent. It prevents a single bad message from blocking the consumer. We configure a 30-day retention on our DLT so operations teams can investigate and reprocess if needed. We also have a retry topic with 1-day retention for transient failures."

### Q7: Explain manual offset commit vs auto-commit.
> "With auto-commit (`enable.auto.commit=true`), offsets are committed periodically regardless of processing status. If the consumer crashes after commit but before processing, the message is lost. With manual commit, we call `acknowledgment.acknowledge()` only after successful processing. If we crash before acknowledging, the message is redelivered — giving us at-least-once delivery."

### Q8: How do you tune Kafka producer for throughput?
> "Three key settings: `linger.ms` (wait time to batch messages), `batch.size` (max batch size), and `compression.type`. We use `linger.ms=20` to accumulate messages, `batch.size=16KB`, and `snappy` compression. This reduces the number of network round-trips and compresses data on the wire."

### Q9: What is the idempotent consumer pattern?
> "Since Kafka provides at-least-once delivery with manual commit, a message might be delivered twice (e.g., consumer crashes after processing but before committing). The idempotent consumer pattern checks if the message was already processed (via a unique eventId in the database) before processing. This converts at-least-once to effectively-once."

### Q10: How does Kafka handle consumer failures and rebalancing?
> "If a consumer stops sending heartbeats (within `session.timeout.ms=30s`), the broker considers it dead and triggers a rebalance. Partitions are redistributed among remaining consumers. We set `heartbeat.interval.ms=10s` (1/3 of session timeout) and `max.poll.interval.ms=5min` to handle long-processing scenarios."

---

## 9. Common Mistakes to Avoid

| Mistake | Why It's Bad | What We Do Instead |
|---------|-------------|--------------------|
| Using `acks=0` for financial data | Messages can be lost | `acks=all` for CP mode |
| Auto-commit offsets | Message loss on crash | Manual commit after processing |
| No idempotency check in consumer | Duplicate processing | Check `existsByEventId()` before processing |
| Using `auto.offset.reset=latest` for audit | Miss historical events | Use `earliest` for audit consumers |
| Not handling deserialization errors | Consumer crash loop | `ErrorHandlingDeserializer` wrapper |
| Blocking the producer thread | Reduced throughput | Async send with `CompletableFuture.whenComplete()` |
| Same consumer group for all services | Only one service gets each message | Different groups for pub/sub |
| Not using message keys | No ordering guarantee | paymentId as key for partition affinity |
| Hardcoding topic names | Typos, inconsistency | Centralized `KafkaTopics` constants class |
| No DLT | Bad messages block consumer | DLT with 30-day retention |

---

## 10. Quick Reference Tables

### Service Ports

| Service | Port | URL |
|---------|------|-----|
| API Gateway | 8080 | `http://localhost:8080` |
| Payment Service | 8081 | `http://localhost:8081` |
| Notification Service | 8082 | `http://localhost:8082` |
| Audit Service | 8083 | `http://localhost:8083` |
| Eureka Dashboard | 8761 | `http://localhost:8761` |
| Kafka | 9092 | `localhost:9092` |
| Kafka UI | 8090 | `http://localhost:8090` |
| Zipkin | 9411 | `http://localhost:9411` |

### Kafka Topics

| Topic | Partitions | Retention | Purpose |
|-------|------------|-----------|----------|
| `payment-events` | 3 | 7 days | Primary payment lifecycle events |
| `notification-events` | 3 | default | Notification dispatch events |
| `audit-events` | 3 | default | Audit/compliance events |
| `payment-events.DLT` | 1 | 30 days | Dead letter (failed messages) |
| `payment-events.retry` | 3 | 1 day | Retry topic (transient failures) |

### Consumer Groups

| Group | Service | Backoff Strategy | Concurrency |
|-------|---------|-----------------|-------------|
| `notification-group` | notification-service | Fixed (1s × 3) | 3 |
| `audit-group` | audit-service | Exponential (1s, ×2, max 30s) | 3 |

### Key Dependencies

| Dependency | Version | Purpose |
|------------|---------|----------|
| Spring Boot | 3.2.5 | Application framework |
| Spring Cloud | 2023.0.1 | Microservices infrastructure |
| Spring Kafka | (managed) | Kafka integration |
| Resilience4j | (managed) | Circuit breaker |
| Micrometer Tracing | 1.2.5 | Distributed tracing |
| OpenTelemetry | 1.36.0 | Telemetry export |
| Springdoc OpenAPI | 2.5.0 | API documentation |
| MapStruct | 1.5.5 | Object mapping |
| Lombok | 1.18.32 | Boilerplate reduction |
| H2 Database | (managed) | In-memory dev database |

---

## 11. How to Run & Test

### Prerequisites
- Java 17+
- Maven 3.8+
- Docker & Docker Compose

### Step 1: Start Infrastructure
```bash
docker-compose up -d
```

### Step 2: Build
```bash
mvn clean install -DskipTests
```

### Step 3: Start Services (in order)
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

### Step 4: Test the Full Flow
```bash
# Senior Technical Architect interview - 1. Initiate a payment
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

# Senior Technical Architect interview - 2. Process the payment
curl -X POST http://localhost:8080/api/v1/payments/{paymentId}/process

# Senior Technical Architect interview - 3. Check audit trail
curl http://localhost:8080/api/v1/audit/payment/{paymentId}

# Senior Technical Architect interview - 4. Verify in Kafka UI
# Senior Technical Architect interview - Open http://localhost:8090 → Topics → payment-events → Messages

# Senior Technical Architect interview - 5. Verify in Zipkin
# Senior Technical Architect interview - Open http://localhost:9411 → Find traces
```

### Step 5: Verify Kafka Behavior
```bash
# Senior Technical Architect interview - List topics
docker exec paycraft-kafka kafka-topics --bootstrap-server localhost:9092 --list

# Senior Technical Architect interview - Describe consumer groups
docker exec paycraft-kafka kafka-consumer-groups --bootstrap-server localhost:9092 --describe --group notification-group
docker exec paycraft-kafka kafka-consumer-groups --bootstrap-server localhost:9092 --describe --group audit-group

# Senior Technical Architect interview - View messages in a topic
docker exec paycraft-kafka kafka-console-consumer --bootstrap-server localhost:9092 --topic payment-events --from-beginning
```

---

## 🎯 Final Interview Tips

1. **Always mention trade-offs** — "We chose CP mode because financial data can't be lost, but this adds ~10ms latency compared to AP mode."
2. **Reference specific configs** — "We set `acks=all` with `enable.idempotence=true` for exactly-once producer semantics."
3. **Explain the WHY** — Don't just say what you did, explain why. "We use manual offset commit because auto-commit can lose messages if the consumer crashes."
4. **Know the numbers** — "Our topic has 3 partitions, 7-day retention, and we batch with `linger.ms=20` and `batch.size=16KB`."
5. **Mention production considerations** — "In production, we'd increase replication factor to 3 and set `min.insync.replicas=2`."
6. **Connect concepts** — "The idempotent consumer pattern works hand-in-hand with manual offset commit to give us effectively-once processing."

---

> **Document Version:** 1.0  
> **Last Updated:** May 31, 2026  
> **Project:** PayCraft Platform  
> **Tech Stack:** Spring Boot 3.2.5 | Spring Cloud 2023.0.1 | Java 17 | Apache Kafka (KRaft) | Resilience4j | Micrometer + OpenTelemetry + Zipkin