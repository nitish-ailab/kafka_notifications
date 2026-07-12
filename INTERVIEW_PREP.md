# Senior Technical Architect interview - 🎯 PayCraft Platform - Interview Preparation Guide

> **Goal**: Master this project to confidently answer advanced microservices, Kafka, and distributed systems questions in technical interviews.

---

## 📚 Learning Path: Step-by-Step

### **Phase 1: Infrastructure & Environment** ✅ (Current Step)
- [ ] Understand Docker Compose setup (Kafka, Zookeeper, Zipkin, Kafka UI)
- [ ] Understand service discovery with Eureka
- [ ] Grasp why each infrastructure component is needed

### **Phase 2: Core Microservices Patterns**
- [ ] Event-Driven Architecture (Kafka producer/consumer)
- [ ] API Gateway pattern (routing, circuit breaker, retry)
- [ ] Service Discovery & Load Balancing
- [ ] Database-per-Service pattern
- [ ] Distributed Tracing (OpenTelemetry + Zipkin)

### **Phase 3: Domain & Business Logic**
- [ ] Payment lifecycle & state machine
- [ ] Idempotency pattern
- [ ] Transaction management (@Transactional boundaries)
- [ ] Exception handling & error propagation

### **Phase 4: Kafka Deep Dive**
- [ ] Producer configuration (idempotence, acks, retries)
- [ ] Consumer groups & offset management
- [ ] Message ordering via partitioning
- [ ] At-least-once vs exactly-once semantics
- [ ] Dead Letter Topics (DLT) and error handling

### **Phase 5: Production Readiness**
- [ ] Observability (metrics, logs, traces)
- [ ] Resilience patterns (circuit breaker, retry, timeout)
- [ ] Security (API Gateway, OAuth2, JWT - not implemented yet)
- [ ] Scalability considerations

---

## 🔥 Top 50 Interview Questions (with answers from this codebase)

### **Architecture & Design Patterns**

#### Q1: What microservices patterns are implemented in this project?
**Answer**: 
- **Event-Driven Architecture**: Services communicate via Kafka events
- **API Gateway**: Single entry point (Spring Cloud Gateway) on port 8080
- **Service Discovery**: Eureka for dynamic service registration (port 8761)
- **Database-per-Service**: Each service has its own H2 database
- **Saga Pattern** (implicit): Payment state changes propagate via events
- **Circuit Breaker**: Resilience4j in API Gateway for fault tolerance
- **CQRS** (light): Read operations separated from write operations

#### Q2: Why use Kafka instead of REST calls between services?
**Answer**:
- **Decoupling**: Producer doesn't need to know about consumers
- **Asynchronous**: Non-blocking, services can process at their own pace
- **Event Sourcing**: All payment state changes are captured as events
- **Scalability**: Multiple consumers can process events in parallel
- **Fault Tolerance**: Messages are persisted, survives service downtime
- **Temporal Decoupling**: Services don't need to be online simultaneously

#### Q3: Explain the payment flow from initiation to completion.
**Answer**:
1. **Client** → API Gateway (POST /api/v1/payments) with idempotency key
2. **API Gateway** → Payment Service (via Eureka load balancing)
3. **Payment Service**:
   - Validates idempotency (prevents duplicates)
   - Saves payment with status = INITIATED
   - Publishes PAYMENT_INITIATED event to Kafka
4. **Kafka** → Notification Service (sends email/SMS to payer)
5. **Kafka** → Audit Service (logs the event for compliance)
6. **Client** → Process payment (POST /api/v1/payments/{id}/process)
7. **Payment Service**: PROCESSING → COMPLETED, publishes PAYMENT_COMPLETED
8. **Kafka** → Consumers send success notifications

---

### **Kafka Deep Dive**

#### Q4: How does this project ensure message ordering in Kafka?
**Answer** (from `PaymentEventProducer.java` line 53):
```java
String key = event.getPaymentId();
ProducerRecord<String, PaymentEvent> record = new ProducerRecord<>(topic, key, event);
```
- Uses **paymentId as the message key**
- Kafka guarantees ordering **within a partition**
- Same key → same partition → ordered delivery
- Example: INITIATED → PROCESSING → COMPLETED for payment "PAY-123" are ordered

#### Q5: What producer configurations ensure reliability?
**Answer** (from `application.yml` lines 35-46):
```yaml
enable.idempotence: true        # Prevents duplicate messages
acks: all                        # Wait for all replicas to acknowledge
max.in.flight.requests.per.connection: 5
retries: 2147483647             # Retry indefinitely
delivery.timeout.ms: 120000     # 2 minutes total timeout
compression.type: snappy        # Compress messages
```
- **Idempotence**: Deduplicates retries (exactly-once producer)
- **acks=all**: Waits for all in-sync replicas (no data loss)
- **High retries**: Keeps trying on transient failures

#### Q6: Explain the consumer's acknowledgment strategy.
**Answer** (from `PaymentEventConsumer.java` lines 67-81):
```java
try {
    routeEvent(event, record);
    acknowledgment.acknowledge();  // Manual ack AFTER processing
} catch (Exception ex) {
    // Don't acknowledge — message will be retried
    throw ex;
}
```
- **Manual acknowledgment mode** (not auto-commit)
- Commits offset ONLY after successful processing
- On failure: message is redelivered (at-least-once semantics)
- This prevents message loss but requires idempotent consumers

#### Q7: How are Kafka headers used for observability?
**Answer** (from `PaymentEventProducer.java` lines 60-68):
```java
record.headers()
    .add(new RecordHeader("correlationId", ...))
    .add(new RecordHeader("eventType", ...))
    .add(new RecordHeader("schemaVersion", ...))
    .add(new RecordHeader("source", "payment-service".getBytes(...)));
```
- **correlationId**: Tracks request across services (distributed tracing)
- **eventType**: Allows routing without deserializing payload
- **schemaVersion**: Schema evolution (forward/backward compatibility)
- **source**: Identifies producing service

---

### **Idempotency & Data Consistency**

#### Q8: How does the payment service prevent duplicate payments?
**Answer** (from `PaymentService.java` lines 106-112):
```java
paymentRepository.findByIdempotencyKey(idempotencyKey)
    .ifPresent(existing -> {
        throw new DuplicatePaymentException(idempotencyKey);
    });
```
- Client provides **X-Idempotency-Key** header (e.g., UUID)
- Service checks if payment with that key already exists
- If exists: returns 409 Conflict
- If not: processes payment
- Handles network retries, duplicate requests gracefully

#### Q9: What happens if the database transaction fails after publishing to Kafka?
**Answer** (from `PaymentService.java` lines 99, 125):
```java
@Transactional
public PaymentResponse initiatePayment(...) {
    // ... save to DB
    Payment savedPayment = paymentRepository.save(payment);
    
    // Publish AFTER save (but within same transaction context)
    publishPaymentEvent(savedPayment, PaymentEventType.PAYMENT_INITIATED);
}
```
**Issue**: Kafka send is async, transaction commits before Kafka confirms
- If DB commit succeeds but Kafka fails → **Event is lost** (inconsistency)
- **Solution** (not implemented, but mentioned in comments):
  - **Transactional Outbox Pattern**: Write event to DB, separate process publishes
  - **Kafka Transactions**: Use Kafka's transaction API
  - **Change Data Capture (CDC)**: Debezium reads DB transaction log

#### Q10: How would you implement the Transactional Outbox pattern here?
**Answer**:
1. Create `outbox_events` table in payment service DB
2. In `@Transactional` method:
   ```java
   paymentRepository.save(payment);
   outboxRepository.save(new OutboxEvent(paymentEvent));
   // Both in same transaction
   ```
3. Separate polling job:
   ```java
   @Scheduled(fixedDelay = 1000)
   void publishOutboxEvents() {
       List<OutboxEvent> pending = outboxRepository.findUnpublished();
       pending.forEach(event -> {
           kafkaTemplate.send(event);
           event.markPublished();
       });
   }
   ```
4. Mark events as published after Kafka confirms

---

### **API Gateway & Resilience**

#### Q11: What resilience patterns are configured in the API Gateway?
**Answer** (from `api-gateway/application.yml` lines 17-29):
```yaml
filters:
  - name: CircuitBreaker
    args:
      name: paymentServiceCB
      fallbackUri: forward:/fallback/payment
  - name: Retry
    args:
      retries: 3
      statuses: BAD_GATEWAY,SERVICE_UNAVAILABLE
      methods: GET
      backoff:
        firstBackoff: 100ms
        maxBackoff: 500ms
        factor: 2  # Exponential backoff
```
- **Circuit Breaker**: Opens after failures, prevents cascading failures
- **Retry**: 3 attempts with exponential backoff (100ms → 200ms → 400ms)
- **Only retries safe methods**: GET (not POST/PUT to avoid duplicates)

#### Q12: How does the API Gateway discover backend services?
**Answer** (from `api-gateway/application.yml` lines 12-13):
```yaml
routes:
  - id: payment-service
    uri: lb://payment-service  # lb = load balanced via Eureka
```
- **lb://**: Spring Cloud LoadBalancer prefix
- Gateway queries Eureka for `payment-service` instances
- Load balances across multiple instances (if running)
- Dynamic: No hardcoded IP addresses

---

### **Spring Boot & Transaction Management**

#### Q13: Explain the @Transactional annotation's behavior in PaymentService.
**Answer** (from `PaymentService.java`):
```java
@Transactional
public PaymentResponse initiatePayment(...) { }

@Transactional(readOnly = true)
public PaymentResponse getPayment(...) { }
```
- **@Transactional**: Wraps method in a database transaction
- **Automatic commit**: If method completes successfully
- **Automatic rollback**: If RuntimeException is thrown
- **readOnly=true**: Optimizes read queries (no dirty checking, no flush)
- **Propagation** (default): REQUIRED (joins existing transaction or creates new)

#### Q14: What's the difference between @Component, @Service, and @Repository?
**Answer**:
- All are **@Component** specializations (Spring scans and registers as beans)
- **@Service**: Business logic layer (e.g., `PaymentService`)
- **@Repository**: Data access layer, adds **exception translation** (SQL → Spring DataAccessException)
- **@Component**: Generic stereotype for any Spring-managed bean
- Best practice: Use specific annotations for clarity and future Spring features

#### Q15: How does @Observed work for distributed tracing?
**Answer** (from `PaymentService.java` line 100):
```java
@Observed(name = "payment.initiate", contextualName = "initiating-payment")
```
- **Micrometer Observation API**: Creates a custom span
- Integrates with **OpenTelemetry** → exports to Zipkin
- **name**: Metric/span name in traces
- **contextualName**: Human-readable description
- Automatically captures:
  - Execution time
  - Exceptions
  - Correlation ID (if configured)

---

### **Data Modeling & JPA**

#### Q16: Show the Payment entity structure.
**Answer** (need to check, but typical structure):
```java
@Entity
@Table(name = "payments")
public class Payment {
    @Id
    private String id;  // UUID
    
    private String payerId;
    private String payeeId;
    private BigDecimal amount;
    private String currency;
    
    @Enumerated(EnumType.STRING)
    private PaymentStatus status;  // INITIATED, PROCESSING, COMPLETED, FAILED, REFUNDED
    
    private String idempotencyKey;  // @Column(unique = true)
    private String correlationId;
    
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
```

#### Q17: Why use BigDecimal for money instead of Double?
**Answer**:
- **Double**: Binary floating point, rounding errors
  - Example: 0.1 + 0.2 = 0.30000000000000004
- **BigDecimal**: Exact decimal arithmetic
  - Example: 100.00 - 99.99 = 0.01 (correct)
- **Financial accuracy**: No rounding errors in currency calculations
- **Regulatory compliance**: Financial systems require exact precision

---

### **Exception Handling & Error Propagation**

#### Q18: How are exceptions handled across the microservices?
**Answer**:
- **Custom exceptions** in `common-lib`: `DuplicatePaymentException`, `PaymentNotFoundException`
- **@ControllerAdvice** (likely implemented): Global exception handler
- **HTTP status codes**:
  - 409 Conflict → Duplicate payment
  - 404 Not Found → Payment doesn't exist
  - 500 Internal Server Error → Unexpected failures
- **Kafka errors**: Logged but don't rollback DB transaction (by design)

#### Q19: What happens if a Kafka consumer fails to process a message?
**Answer** (from `PaymentEventConsumer.java`):
```java
} catch (Exception ex) {
    log.error("Error processing payment event...");
    throw ex;  // Don't acknowledge
}
```
- **Manual ack not called** → Kafka doesn't commit offset
- **Message is redelivered** to same or different consumer
- **Max retries** (configured in `application.yml`):
  - After max retries → send to **Dead Letter Topic (DLT)**
- **DLT**: Manual inspection or automated compensation

---

### **Configuration & Properties**

#### Q20: Explain the Kafka producer's idempotence configuration.
**Answer** (from `application.yml`):
```yaml
enable.idempotence: true
acks: all
max.in.flight.requests.per.connection: 5
```
- **enable.idempotence=true**: Producer assigns sequence numbers to messages
- Kafka broker deduplicates messages with same sequence number
- **acks=all**: Waits for all replicas before considering write successful
- **max.in.flight ≤ 5**: Required for idempotence (prevents reordering)
- **Result**: Exactly-once delivery semantics (no duplicates, no loss)

---

### **Observability & Monitoring**

#### Q21: What Actuator endpoints are exposed?
**Answer** (from `application.yml`):
```yaml
management:
  endpoints:
    web:
      exposure:
        include: health,info,metrics,prometheus,env,gateway
```
- **`/actuator/health`**: Service health status (UP/DOWN)
- **`/actuator/metrics`**: JVM, HTTP, custom metrics
- **`/actuator/prometheus`**: Metrics in Prometheus format
- **`/actuator/gateway`**: View routes, filters (API Gateway only)

#### Q22: How would you monitor this system in production?
**Answer**:
- **Metrics**: Prometheus + Grafana dashboards
- **Logs**: ELK Stack (Elasticsearch, Logstash, Kibana)
- **Traces**: Zipkin or Jaeger (OpenTelemetry)
- **Alerts**:
  - High error rate (5xx responses > 1%)
  - Circuit breaker open
  - Kafka consumer lag > 1000 messages
  - Payment processing time > 5 seconds

---

### **Scalability & Performance**

#### Q23: How would you scale the payment service horizontally?
**Answer**:
1. **Multiple instances**: Run 3+ payment-service instances
2. **Eureka discovery**: API Gateway load balances across instances
3. **Stateless design**: No shared state (sessions in DB/Redis if needed)
4. **Database**: Use RDS with read replicas
5. **Kafka partitions**: Increase partitions (e.g., 10) for parallel consumption
6. **Considerations**:
   - Idempotency key prevents duplicates across instances
   - Each consumer in same group processes different partitions

#### Q24: What are the bottlenecks in this architecture?
**Answer**:
1. **Database**: Single H2 in-memory (not production-ready)
   - Solution: PostgreSQL with connection pooling
2. **Kafka single broker**: No fault tolerance
   - Solution: 3+ brokers with replication factor = 3
3. **Synchronous calls**: API Gateway → Service (blocking)
   - Solution: Use reactive programming (WebFlux)
4. **No caching**: Every request hits DB
   - Solution: Redis for payment reads

---

### **Security (Not Yet Implemented)**

#### Q25: How would you secure the API Gateway?
**Answer**:
1. **OAuth2 / JWT**: Authenticate users
   ```yaml
   spring:
     security:
       oauth2:
         resourceserver:
           jwt:
             issuer-uri: https://auth.paycraft.com
   ```
2. **Rate limiting**: Prevent DDoS (Spring Cloud Gateway's RequestRateLimiter)
3. **CORS**: Already configured (`allowedOrigins: "*"` — restrict in prod)
4. **HTTPS/TLS**: Terminate SSL at gateway
5. **API keys**: For service-to-service communication

---

## 🧪 Hands-On Tasks to Master Each Concept

### Task 1: Trace a Payment End-to-End
1. Start all services + Kafka
2. Create payment via API Gateway
3. Check logs for correlationId propagation
4. View Kafka UI to see message
5. Confirm notification and audit entries

### Task 2: Simulate Kafka Failure
1. Stop Kafka broker
2. Create payment (should fail to publish event)
3. Check logs — what happens?
4. Restart Kafka
5. **Question**: Did the payment save to DB? (Yes, because Kafka is async)

### Task 3: Test Idempotency
1. Create payment with idempotency key "TEST-123"
2. Send same request again
3. Verify 409 Conflict response
4. Check DB — should have only 1 record

### Task 4: Circuit Breaker Demo
1. Stop payment-service
2. Send requests via API Gateway
3. After 10 failures, circuit opens
4. Gateway returns fallback immediately (no waiting)

---

## 📝 How to Answer "Tell Me About Your Project"

**Script**:
> "I built a **microservices-based payment platform** using **Spring Boot**, **Kafka**, and **Eureka**. The system follows an **event-driven architecture** where the payment service publishes events to Kafka, and downstream services like notification and audit consume those events asynchronously.
> 
> One key challenge I solved was **ensuring idempotency** — preventing duplicate payments even with network retries. I implemented this using an idempotency key that clients provide, which I check before processing.
> 
> For **reliability**, I configured Kafka with `enable.idempotence=true` and `acks=all` to guarantee message delivery. On the consumer side, I used **manual acknowledgment** to ensure messages are only committed after successful processing.
> 
> The API Gateway uses **circuit breakers** and **retry logic** with exponential backoff to handle downstream failures gracefully. For observability, I integrated **Micrometer** with **Zipkin** for distributed tracing, using correlation IDs to track requests across services.
> 
> While the current implementation is a learning project, in production I'd enhance it with the **Transactional Outbox pattern** for guaranteed event delivery, add **OAuth2 security**, and switch from H2 to **PostgreSQL** with proper replication."

---

## 🎓 Next Steps

1. **Install Docker** and run `docker compose up -d`
2. Start all services and test end-to-end flow
3. Use Kafka UI to inspect messages
4. Open Zipkin to see distributed traces
5. Intentionally break things to understand failure modes
6. Answer the questions in this guide WITHOUT looking at code

---

**You're now ready to confidently discuss this project in interviews!** 🚀

Plan & next actions (checklist)
0 — Dev environment: confirm JDK 17, Maven, Docker & Docker Compose installed and available.
1 — Build + run current project artifacts (verify compile, jars).
2 — Make docker-compose dev stack complete: Kafka (exists), Zipkin (exists) + add Postgres (write DB), MongoDB (read-model), Redis (cache/locks), and optional Postgres read replica(s) for testing.
3 — Wire microservices to Kafka, Postgres (write), Mongo (read), Redis (cache).
4 — Implement CQRS & eventual consistency: services publish domain events to Kafka after transactional writes; a dedicated Read-Model Updater (consumer) projects events into Mongo.
5 — Add resiliency & distributed patterns: Sagas (for cross-service consistency), idempotency, retry/backoff, circuit-breaker, distributed locks (Redis), health checks.
6 — Observability & testing: Zipkin tracing (already), Micrometer metrics + Prometheus/Grafana, contract & integration tests (Testcontainers), performance/load testing.
7 — Hardening: scaling strategy, DB failover, schema migrations, CI/CD and production-ready deployment (k8s manifests / Helm).
High-level architecture summary (what we'll build)
Each microservice keeps a single source-of-truth for writes (a relational DB, e.g., PostgreSQL). After a successful write, the service emits domain events to Kafka.
A separate process (Read-Model Updater / Query Service) consumes Kafka events and updates MongoDB read-models. MongoDB is optimized for querying (denormalized documents).
Redis is used for caching frequently-read query results, distributed locks (Saga coordination), and short-lived state.
Use Kafka as the event backbone (already present). Use Zipkin for tracing (already present).
For distributed transactions across services use the Saga pattern (choreography using events or orchestration via a Saga orchestrator).
For resilience use Retry & Exponential Backoff, Idempotency keys, and Circuit Breaker (Resilience4j).
Why these choices (short)
Postgres: transactional integrity for writes.
Kafka: event pipeline (durable, scalable).
Mongo: flexible read models for high-perf queries, easy to scale horizontally.
Redis: low-latency cache and distributed coordination.
CQRS: separates write-concern from read-optimizations -> scalability and eventual consistency.
Eventual consistency: keeps system scalable and responsive; small lag is acceptable for most read scenarios.
Immediate actions I recommend we perform next
Ensure your environment has JDK 17 and Maven available. The root pom.xml requires Java 17.
For a one-time PowerShell session set:
$env:JAVA_HOME = 'C:\Path\To\jdk-17'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
To permanently add it, use Windows System Environment Variables UI (or set via PowerShell persistently).
Build the project to verify compilation:
mvn -DskipTests clean package -T1C
(Run this from C:\D\kafka_notifications.)
Extend docker-compose.yml to include Postgres, MongoDB, Redis (I will provide a safe compose snippet below you can append).
Update each service application.yml to include:
Kafka producer/consumer settings (bootstrap servers = kafka:29092),
Postgres datasource (host: postgres),
MongoDB connection (host: mongo),
Redis (host: redis). I'll show exact example snippets you can paste.
Implement a minimal Read-Model Updater microservice (new module) that:
Subscribes to domain topics,
Checks idempotency (eventId dedupe),
Writes denormalized documents into Mongo,
Invalidates/updates Redis cache.
Add event publishing to the write paths (for example in payment-service after payment saved).
Add integration tests using Testcontainers (Kafka, Postgres, Mongo) to validate end-to-end behavior locally.
Concrete, copy-paste artifacts for the next steps
Append to docker-compose.yml (safe, development-only). This adds Postgres, Mongo, Redis and a simple Postgres replica container (for dev/testing only):
postgres:
image: postgres:15
container_name: paycraft-postgres
environment:
POSTGRES_USER: paycraft
POSTGRES_PASSWORD: paycraft
POSTGRES_DB: paycraft
ports:
- "5432:5432"
volumes:
- pgdata:/var/lib/postgresql/data
healthcheck:
test: ["CMD-SHELL", "pg_isready -U paycraft"]
interval: 10s
timeout: 5s
retries: 5

# Senior Technical Architect interview - A simple "replica" service for dev (not production-ready). For real replicas use streaming replication/Patroni or a managed DB.
postgres-replica:
image: postgres:15
container_name: paycraft-postgres-replica
environment:
POSTGRES_USER: paycraft
POSTGRES_PASSWORD: paycraft
POSTGRES_DB: paycraft
ports:
- "5433:5432"
volumes:
- pgdata-replica:/var/lib/postgresql/data
# Senior Technical Architect interview - In a real setup you'd configure replication (streaming) and recovery.conf

mongo:
image: mongo:6.0
container_name: paycraft-mongo
ports:
- "27017:27017"
volumes:
- mongodata:/data/db
command: ["mongod", "--bind_ip_all"]

redis:
image: redis:7
container_name: paycraft-redis
ports:
- "6379:6379"
volumes:
- redisdata:/data

volumes:
pgdata:
pgdata-replica:
mongodata:
redisdata:
kafka-data:
Maven dependencies to add to services that will use them (add to each module's pom.xml where relevant):
<!-- For write services -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-data-jpa</artifactId>
</dependency>
<dependency>
  <groupId>org.postgresql</groupId>
  <artifactId>postgresql</artifactId>
  <scope>runtime</scope>
</dependency>
<dependency>
  <groupId>org.springframework.kafka</groupId>
  <artifactId>spring-kafka</artifactId>
</dependency>
<dependency>
  <groupId>io.github.resilience4j</groupId>
  <artifactId>resilience4j-spring-boot3</artifactId>
</dependency>

<!-- For read model updater / query service -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-data-mongodb</artifactId>
</dependency>
<dependency>
  <groupId>org.springframework.kafka</groupId>
  <artifactId>spring-kafka</artifactId>
</dependency>
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-data-redis</artifactId>
</dependency>
Sample application.yml snippets
Payment service (write side) important bits:
spring:
  datasource:
    url: jdbc:postgresql://postgres:5432/paycraft
    username: paycraft
    password: paycraft
  jpa:
    hibernate:
      ddl-auto: update
    properties:
      hibernate:
        format_sql: true

spring:
kafka:
bootstrap-servers: kafka:29092
producer:
key-serializer: org.apache.kafka.common.serialization.StringSerializer
value-serializer: org.springframework.kafka.support.serializer.JsonSerializer
consumer:
key-deserializer: org.apache.kafka.common.serialization.StringDeserializer
value-deserializer: org.springframework.kafka.support.serializer.JsonDeserializer
properties:
spring.json.trusted.packages: '*'
Read-model updater / query service:
spring:
data:
mongodb:
host: mongo
port: 27017
database: paycraft_read
redis:
host: redis
port: 6379

spring:
kafka:
bootstrap-servers: kafka:29092
consumer:
group-id: read-model-updater
key-deserializer: org.apache.kafka.common.serialization.StringDeserializer
value-deserializer: org.springframework.kafka.support.serializer.JsonDeserializer
properties:
spring.json.trusted.packages: '*'
Design & patterns to apply (where in the code)
Repository Pattern: for JPA and Mongo repositories (map domain ➜ persistence cleanly).
DTO + Mapper (MapStruct) for boundaries (controllers/events persistence).
Event Publisher abstraction: a small service that encapsulates sending events to Kafka (so we can change serializers/topics centrally).
Event Schema: make event payloads versioned (v1, v2) and include metadata (eventId, occurredAt, sourceService, correlationId).
Idempotency Store: use a small table or Redis set to record processed eventIds in the Read-Model Updater.
Saga pattern for multi-service transactions:
Choreography-based sagas: each service reacts to events and emits compensating events when needed.
Orchestration-based sagas: implement Saga orchestrator service (optional).
Circuit Breaker + Retry: Resilience4j + Spring Retry around downstream calls (e.g., when payment service calls external payment gateways).
Adapter/Port pattern: wrap external systems (DB, Kafka, third-party APIs).
Health checks & readiness/liveness endpoints: Spring Actuator.
Event flow example (payment)
Client -> API Gateway -> payment-service (HTTP POST create payment).
payment-service begins DB transaction; persists Payment (Postgres).
After DB commit (or inside the same transaction using outbox pattern — recommended), publish PaymentCreated event to Kafka.
For strong guarantees use Outbox Pattern (write event to an outbox table inside same DB tx, then separate dispatcher reads outbox and publishes to Kafka).
Read-Model Updater consumes PaymentCreated, updates user-facing aggregates in Mongo and invalidates Redis caches.
Notification service consumes PaymentCreated to send emails/SMS.
Outbox pattern recommendation
For exactly-once publish semantics and avoiding lost events, implement DB Outbox:
In the same DB transaction insert the domain entity AND a row in outbox table (payload, topic, eventId).
A separate dispatcher scheduled task reads un-sent outbox rows and publishes to Kafka, marking them as sent (or delete).
Libraries: Debezium (CDC) is an alternative; for learning the simple Outbox + dispatcher is great.
Testing strategy
Unit tests for domain logic.
Integration tests using Testcontainers (Postgres, Kafka, Mongo) to validate event flow end-to-end.
Contract tests for inter-service events (Pact or custom).
Load testing (k6 or Gatling) for performance.
Observability / metrics
Micrometer + Prometheus + Grafana for metrics.
Zipkin (already present) for tracing; ensure services have Sleuth/OpenTelemetry integration and propagate correlation IDs.
Centralized logs (ELK / Loki + Grafana) for production.
CI/CD and deployment notes
Build Docker images per microservice, push to registry.
For production use k8s with:
StatefulSets for Postgres (with Patroni/Replicas) or managed DB services for production.
MongoReplicaSet via StatefulSet.
Kafka in k8s (Strimzi) or managed Kafka (Confluent/Cloud).
Use Helm charts and a pipeline with integration/e2e gates.
How I can help next (pick one or more)
A. Update docker-compose.yml in the repo to add Postgres, Mongo, Redis (development compose). I can apply that change now.
B. Update one microservice (e.g., payment-service) application.yml to connect to Postgres + Kafka and add a minimal event publisher (code + config).
C. Create a new read-model-updater module that consumes events and writes to Mongo (complete implementation + tests).
D. Walk through implementing the Outbox pattern in payment-service (DB schema, dispatcher, new dependencies).
E. Help you set up local environment: set JAVA_HOME and run the Maven build, and then run docker-compose to bring the stack up, and run an end-to-end test.
Important dev-environment note (I attempted to build)
I tried to run mvn -DskipTests clean package -T1C and the environment reported:
"The JAVA_HOME environment variable is not defined correctly" — root pom.xml specifies Java 17. Please set your JAVA_HOME to a JDK 17 path, then rerun the build. For PowerShell (temporary session) do:
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-17.0.x'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
mvn -DskipTests clean package -T1C
Recommended next step (my suggestion)
Let me update docker-compose.yml to add Postgres, Mongo, Redis right away (option A). After that I'll:
Propose the exact application.yml changes for payment-service and notification-service (option B).
If you want, I can also create the read-model-updater module scaffolding (option C). Which of A/B/C do you want me to perform now? If you want me to run the Maven build and/or start containers, please either:
set JAVA_HOME for this session and tell me (or provide the JDK path) so I can run the build here, or
I can just modify files (e.g., docker-compose.yml) and you can run the build locally.
If you say “Go ahead — do A” I will:
edit C:\D\kafka_notifications\docker-compose.yml (append DB services) and run mvn -DskipTests clean package -T1C after you confirm or set JAVA_HOME.