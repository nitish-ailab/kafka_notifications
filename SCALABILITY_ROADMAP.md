# Senior Technical Architect interview - 🏗️ PayCraft Platform - Scalability Roadmap & Action Plan

**Status**: 🚀 In Progress  
**Last Updated**: June 26, 2026  
**Target**: Production-Grade Scalable Microservices with CQRS, Eventual Consistency, Redis, MongoDB, PostgreSQL, Event Sourcing

---

## 📋 Phase Overview (8 Phases Total)

### Phase 1: ✅ Environment & Build Setup (COMPLETED)
- [x] Verify JDK 17 installation
- [x] Confirm Maven 3.8+ availability
- [x] Ensure Docker & Docker Compose ready
- [x] Build all modules successfully

### Phase 2: 🔄 Infrastructure Stack Enhancement (IN PROGRESS)
- [ ] Extend `docker-compose.yml` with:
  - [ ] PostgreSQL 15 (primary write DB)
  - [ ] PostgreSQL replica (read replica for learning)
  - [ ] MongoDB 6.0 (read-model store)
  - [ ] Redis 7 (cache + distributed locks)
- [ ] Start docker compose stack

### Phase 3: Database Schema & Migrations
- [ ] Create PostgreSQL schemas for each service
- [ ] Implement Liquibase/Flyway for migrations
- [ ] Create MongoDB indexes for read models
- [ ] Set up test data seeds

### Phase 4: Implement CQRS & Event Sourcing
- [ ] Create `Event` entity in PostgreSQL (outbox table)
- [ ] Implement Outbox Pattern in payment-service
- [ ] Create `PaymentEvent`, `NotificationEvent` domain events
- [ ] Create event dispatcher service
- [ ] Add event versioning & schema registry

### Phase 5: Read-Model Updater Service (New Module)
- [ ] Create new `read-model-updater` module
- [ ] Implement Kafka consumer for events
- [ ] Create MongoDB document schemas
- [ ] Implement idempotency checks (Redis)
- [ ] Add cache invalidation logic

### Phase 6: Resilience & Distributed Patterns
- [ ] Add Resilience4j (Circuit Breaker, Retry, Bulkhead)
- [ ] Implement Saga pattern for distributed transactions
- [ ] Add distributed locks (Redis)
- [ ] Implement idempotency key storage
- [ ] Add retry with exponential backoff

### Phase 7: Observability & Monitoring
- [ ] Configure Micrometer metrics
- [ ] Set up Prometheus scraping
- [ ] Add Grafana dashboards
- [ ] Enable Zipkin tracing (fix dependency)
- [ ] Add structured logging (JSON)
- [ ] Create health checks & readiness probes

### Phase 8: Testing & Production Hardening
- [ ] Create integration tests (Testcontainers)
- [ ] Load testing with k6/Gatling
- [ ] Contract testing for inter-service events
- [ ] Add CI/CD pipeline (GitHub Actions / GitLab CI)
- [ ] Create Kubernetes manifests
- [ ] Add production deployment checklist

---

## 🎯 PHASE 2 DETAILS: Infrastructure Stack Enhancement

### Task 2.1: Update docker-compose.yml with PostgreSQL, MongoDB, Redis

**File**: `C:\D\kafka_notifications\docker-compose.yml`

**Action**: Append the following services to existing compose file (keep Kafka + Zipkin + Kafka UI):

```yaml
  # ===== PostgreSQL (Primary Write Database) =====
  postgres:
    image: postgres:15-alpine
    container_name: paycraft-postgres
    environment:
      POSTGRES_USER: paycraft
      POSTGRES_PASSWORD: paycraft123
      POSTGRES_DB: paycraft
    ports:
      - "5432:5432"
    volumes:
      - pgdata:/var/lib/postgresql/data
      - ./scripts/init-postgres.sql:/docker-entrypoint-initdb.d/init.sql
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U paycraft -d paycraft"]
      interval: 10s
      timeout: 5s
      retries: 5
    networks:
      - paycraft-net

  # ===== PostgreSQL Replica (for learning failover patterns) =====
  postgres-replica:
    image: postgres:15-alpine
    container_name: paycraft-postgres-replica
    environment:
      POSTGRES_USER: paycraft
      POSTGRES_PASSWORD: paycraft123
      POSTGRES_DB: paycraft
    ports:
      - "5433:5432"
    volumes:
      - pgdata-replica:/var/lib/postgresql/data
    depends_on:
      postgres:
        condition: service_healthy
    networks:
      - paycraft-net
    # Note: For real replication, configure streaming replication in production

  # ===== MongoDB (Read-Model Store - CQRS) =====
  mongo:
    image: mongo:6.0-alpine
    container_name: paycraft-mongo
    environment:
      MONGO_INITDB_ROOT_USERNAME: admin
      MONGO_INITDB_ROOT_PASSWORD: admin123
    ports:
      - "27017:27017"
    volumes:
      - mongodata:/data/db
    command: ["mongod", "--bind_ip_all", "--replSet", "rs0"]
    healthcheck:
      test: ["CMD", "mongosh", "--eval", "db.adminCommand('ping')"]
      interval: 10s
      timeout: 5s
      retries: 5
    networks:
      - paycraft-net

  # ===== Redis (Cache + Distributed Locks) =====
  redis:
    image: redis:7-alpine
    container_name: paycraft-redis
    ports:
      - "6379:6379"
    volumes:
      - redisdata:/data
    command: ["redis-server", "--appendonly", "yes"]
    healthcheck:
      test: ["CMD", "redis-cli", "ping"]
      interval: 10s
      timeout: 5s
      retries: 5
    networks:
      - paycraft-net

volumes:
  pgdata:
    driver: local
  pgdata-replica:
    driver: local
  mongodata:
    driver: local
  redisdata:
    driver: local
  kafka-data:
    driver: local

networks:
  paycraft-net:
    driver: bridge
```

**Status**: ⏳ Pending creation

---

### Task 2.2: Create PostgreSQL init script

**File**: `C:\D\kafka_notifications\scripts\init-postgres.sql`

**Action**: Create initialization script:

```sql
-- Create databases for each service
CREATE DATABASE payment_service;
CREATE DATABASE notification_service;
CREATE DATABASE audit_service;
CREATE DATABASE query_service;

-- Connect to payment_service and create tables
\c payment_service;

-- Payments table (Write model)
CREATE TABLE payments (
  id UUID PRIMARY KEY,
  payer_id VARCHAR(255) NOT NULL,
  payee_id VARCHAR(255) NOT NULL,
  amount DECIMAL(19, 2) NOT NULL,
  currency VARCHAR(3) NOT NULL,
  status VARCHAR(50) NOT NULL,
  payment_method VARCHAR(50),
  description TEXT,
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  version BIGINT DEFAULT 0
);

-- Outbox table (for Outbox pattern - ensures event publishing reliability)
CREATE TABLE outbox (
  id BIGSERIAL PRIMARY KEY,
  event_id UUID NOT NULL UNIQUE,
  aggregate_id UUID NOT NULL,
  aggregate_type VARCHAR(100) NOT NULL,
  event_type VARCHAR(255) NOT NULL,
  payload JSONB NOT NULL,
  timestamp TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  published BOOLEAN DEFAULT FALSE,
  published_at TIMESTAMP,
  CONSTRAINT outbox_published_idx UNIQUE (event_id) WHERE published = FALSE
);

-- Idempotency store (for idempotent operations)
CREATE TABLE idempotency_keys (
  idempotency_key VARCHAR(255) PRIMARY KEY,
  aggregate_id UUID NOT NULL,
  response JSONB,
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  expires_at TIMESTAMP,
  CONSTRAINT idempotency_expires_idx CHECK (expires_at > created_at)
);

-- Indexes
CREATE INDEX idx_payments_status ON payments(status);
CREATE INDEX idx_payments_payer ON payments(payer_id);
CREATE INDEX idx_outbox_published ON outbox(published, timestamp);
CREATE INDEX idx_idempotency_expires ON idempotency_keys(expires_at);

-- Create notifications table in notification_service database
\c notification_service;

CREATE TABLE notifications (
  id BIGSERIAL PRIMARY KEY,
  payment_id UUID NOT NULL,
  recipient VARCHAR(255) NOT NULL,
  notification_type VARCHAR(50) NOT NULL,
  status VARCHAR(50) NOT NULL,
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  sent_at TIMESTAMP
);

CREATE INDEX idx_notifications_payment ON notifications(payment_id);
CREATE INDEX idx_notifications_status ON notifications(status);

-- Create audit_service database tables
\c audit_service;

CREATE TABLE audit_logs (
  id BIGSERIAL PRIMARY KEY,
  event_id UUID NOT NULL UNIQUE,
  aggregate_id UUID NOT NULL,
  event_type VARCHAR(255) NOT NULL,
  payload JSONB NOT NULL,
  source_service VARCHAR(100),
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_audit_aggregate ON audit_logs(aggregate_id);
CREATE INDEX idx_audit_event_type ON audit_logs(event_type);
```

**Status**: ⏳ Pending creation

---

### Task 2.3: Update service application.yml files for PostgreSQL + Kafka + Redis + MongoDB

**Files to Update**:
1. `payment-service/src/main/resources/application.yml`
2. `notification-service/src/main/resources/application.yml`
3. `audit-service/src/main/resources/application.yml`
4. (New) `read-model-updater/src/main/resources/application.yml`

**Example for payment-service**:

```yaml
spring:
  application:
    name: payment-service
  datasource:
    url: jdbc:postgresql://postgres:5432/payment_service
    username: paycraft
    password: paycraft123
    driver-class-name: org.postgresql.Driver
  jpa:
    hibernate:
      ddl-auto: validate  # Use Liquibase/Flyway in production
    properties:
      hibernate:
        dialect: org.hibernate.dialect.PostgreSQL15Dialect
        format_sql: true
        jdbc:
          batch_size: 20
          fetch_size: 50
  kafka:
    bootstrap-servers: kafka:29092
    producer:
      key-serializer: org.apache.kafka.common.serialization.StringSerializer
      value-serializer: org.springframework.kafka.support.serializer.JsonSerializer
      properties:
        enable.idempotence: "true"
        acks: "all"
        retries: 3
        linger.ms: 10
        batch.size: 32768
        compression.type: snappy
    consumer:
      bootstrap-servers: kafka:29092
      group-id: payment-service
      key-deserializer: org.apache.kafka.common.serialization.StringDeserializer
      value-deserializer: org.springframework.kafka.support.serializer.JsonDeserializer
      properties:
        isolation.level: read_committed
        max.poll.records: 100
        session.timeout.ms: 30000
        heartbeat.interval.ms: 10000
  redis:
    host: redis
    port: 6379
    timeout: 2000ms
    jedis:
      pool:
        max-active: 20
        max-idle: 10
        min-idle: 5

management:
  endpoints:
    web:
      exposure:
        include: health,info,metrics,prometheus
  metrics:
    export:
      prometheus:
        enabled: true
  tracing:
    enabled: false  # Will enable in Phase 7

logging:
  level:
    com.paycraft: DEBUG
    org.springframework.kafka: INFO
```

**Status**: ⏳ Pending creation

---

### Task 2.4: Add Maven dependencies for PostgreSQL, MongoDB, Redis

**Files to Update**:
1. Root `pom.xml` (add to dependencyManagement)
2. Each service's `pom.xml`

**Dependencies to add**:

```xml
<!-- PostgreSQL Driver -->
<dependency>
  <groupId>org.postgresql</groupId>
  <artifactId>postgresql</artifactId>
  <scope>runtime</scope>
</dependency>

<!-- Spring Data JPA -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-data-jpa</artifactId>
</dependency>

<!-- Spring Data MongoDB -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-data-mongodb</artifactId>
</dependency>

<!-- Spring Data Redis -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-data-redis</artifactId>
</dependency>

<!-- Lettuce (Redis client) -->
<dependency>
  <groupId>io.lettuce</groupId>
  <artifactId>lettuce-core</artifactId>
</dependency>

<!-- Resilience4j -->
<dependency>
  <groupId>io.github.resilience4j</groupId>
  <artifactId>resilience4j-spring-boot3</artifactId>
  <version>2.1.0</version>
</dependency>

<!-- Liquibase for DB migrations -->
<dependency>
  <groupId>org.liquibase</groupId>
  <artifactId>liquibase-core</artifactId>
</dependency>

<!-- MapStruct for DTO mapping -->
<dependency>
  <groupId>org.mapstruct</groupId>
  <artifactId>mapstruct</artifactId>
  <version>${mapstruct.version}</version>
</dependency>
<dependency>
  <groupId>org.mapstruct</groupId>
  <artifactId>mapstruct-processor</artifactId>
  <version>${mapstruct.version}</version>
  <scope>provided</scope>
</dependency>
```

**Status**: ⏳ Pending creation

---

### Task 2.5: Run Docker Compose & verify all services are healthy

**Commands**:
```bash
# Senior Technical Architect interview - From C:\D\kafka_notifications
docker-compose up -d

# Senior Technical Architect interview - Verify all services are running and healthy
docker-compose ps

# Senior Technical Architect interview - Check logs
docker-compose logs -f postgres
docker-compose logs -f mongo
docker-compose logs -f redis
docker-compose logs -f kafka
```

**Expected Output**:
```
NAME                  STATUS
paycraft-postgres     Up (healthy)
paycraft-postgres-replica Up
paycraft-mongo        Up (healthy)
paycraft-redis        Up (healthy)
paycraft-kafka        Up (healthy)
paycraft-kafka-ui     Up
paycraft-zipkin       Up
```

**Status**: ⏳ Pending execution

---

## 📊 PHASE 3: Database Schema & Migrations

### Task 3.1: Implement Liquibase for database version control
- Create `db/changelog/db.changelog-master.xml`
- Create versioned migration files for each table
- Ensure idempotent migrations

### Task 3.2: Create PostgreSQL schemas for each service
- payment_service: payments, outbox, idempotency_keys
- notification_service: notifications
- audit_service: audit_logs
- query_service: read_models (payments_summary, user_statistics)

### Task 3.3: Create MongoDB collections and indexes
- payments_summary (read model)
- user_transaction_history
- transaction_metrics

**Status**: ⏳ Pending

---

## 🎯 PHASE 4: CQRS & Event Sourcing Implementation

### Task 4.1: Create Domain Events
**Files to create**:
- `common-lib/src/main/java/com/paycraft/common/event/DomainEvent.java` (base class)
- `common-lib/src/main/java/com/paycraft/common/event/PaymentCreatedEvent.java`
- `common-lib/src/main/java/com/paycraft/common/event/PaymentProcessedEvent.java`
- `common-lib/src/main/java/com/paycraft/common/event/PaymentFailedEvent.java`

### Task 4.2: Implement Outbox Pattern in payment-service
**Files to create**:
- `payment-service/src/main/java/com/paycraft/payment/outbox/OutboxEvent.java` (JPA entity)
- `payment-service/src/main/java/com/paycraft/payment/outbox/OutboxRepository.java`
- `payment-service/src/main/java/com/paycraft/payment/outbox/OutboxPublisher.java` (publishes to Kafka)
- `payment-service/src/main/java/com/paycraft/payment/outbox/OutboxDispatcher.java` (scheduled task)

### Task 4.3: Event Publisher Service
**File to create**:
- `common-lib/src/main/java/com/paycraft/common/event/EventPublisher.java` (interface)
- `payment-service/src/main/java/com/paycraft/payment/event/KafkaEventPublisher.java` (implementation)

**Status**: ⏳ Pending

---

## 🔄 PHASE 5: Read-Model Updater Service (NEW MODULE)

### Task 5.1: Create new Maven module `read-model-updater`

**Module structure**:
```
read-model-updater/
├── pom.xml
├── src/main/
│   ├── java/com/paycraft/readmodel/
│   │   ├── ReadModelUpdaterApplication.java
│   │   ├── consumer/
│   │   │   ├── PaymentEventConsumer.java
│   │   │   └── NotificationEventConsumer.java
│   │   ├── service/
│   │   │   ├── PaymentReadModelService.java
│   │   │   └── IdempotencyService.java
│   │   ├── repository/
│   │   │   └── PaymentSummaryRepository.java (MongoDB)
│   │   ├── document/
│   │   │   └── PaymentSummary.java (MongoDB document)
│   │   └── config/
│   │       ├── MongoConfig.java
│   │       └── KafkaConsumerConfig.java
│   └── resources/
│       └── application.yml
└── src/test/...
```

### Task 5.2: Implement Kafka consumer with idempotency
- Subscribe to payment-events topic
- Check Redis for processed eventId (idempotency)
- Write to MongoDB
- Mark eventId in Redis
- Handle errors with DLT

### Task 5.3: Create MongoDB read model documents
- PaymentSummary (denormalized view of payment)
- UserTransactionHistory (user-centric view)
- AnalyticsMetrics (aggregated statistics)

**Status**: ⏳ Pending

---

## 🛡️ PHASE 6: Resilience & Distributed Patterns

### Task 6.1: Add Resilience4j Configuration
**Files to create**:
- `config/Resilience4jConfig.java` (Circuit Breaker, Retry, Bulkhead)

**Example configuration**:
```java
@Configuration
public class Resilience4jConfig {
  @Bean
  public CircuitBreaker paymentGatewayCircuitBreaker() {
    return CircuitBreaker.of("paymentGateway", CircuitBreakerConfig.custom()
      .failureRateThreshold(50.0f)
      .slowCallRateThreshold(50.0f)
      .slowCallDurationThreshold(Duration.ofSeconds(2))
      .waitDurationInOpenState(Duration.ofSeconds(10))
      .build());
  }
}
```

### Task 6.2: Implement Saga Pattern
- Choreography-based for simple flows
- Orchestration-based for complex flows (optional)
- Compensating transactions on failure

### Task 6.3: Distributed Locks (Redis)
- Implement lock acquisition/release for critical sections
- Used in Saga orchestration
- Prevent duplicate payment processing

### Task 6.4: Idempotency Key Pattern
- Extract X-Idempotency-Key from HTTP header
- Store request in Redis/DB with 24h TTL
- Return cached response if duplicate request arrives

**Status**: ⏳ Pending

---

## 📊 PHASE 7: Observability & Monitoring

### Task 7.1: Fix Zipkin Tracing
- Add missing Zipkin reporter dependency
- Re-enable tracing in application.yml
- Verify traces appear in Zipkin UI

### Task 7.2: Add Prometheus Metrics
- Configure Micrometer
- Create custom metrics (payment count, latency)
- Expose /actuator/prometheus endpoint

### Task 7.3: Create Grafana Dashboards
- Import Prometheus datasource
- Create dashboards for:
  - Payment service metrics
  - Kafka topic metrics
  - Database performance

### Task 7.4: Structured Logging
- Add logback-spring.xml for JSON logging
- Include traceId, spanId in logs
- Send logs to centralized store (ELK/Loki)

**Status**: ⏳ Pending

---

## 🧪 PHASE 8: Testing & Production Hardening

### Task 8.1: Integration Tests with Testcontainers
- Spin up PostgreSQL, MongoDB, Kafka, Redis in tests
- Test CQRS flow end-to-end
- Verify event publishing and consumption

### Task 8.2: Load Testing
- Use k6 or Gatling for load tests
- Simulate 1000 concurrent payment requests
- Monitor system behavior under load

### Task 8.3: Contract Testing
- Use Pact for inter-service event contracts
- Ensure producer/consumer compatibility

### Task 8.4: CI/CD Pipeline
- Create GitHub Actions workflow
- Build → Test → Docker image → Push to registry
- Deploy to staging/production

### Task 8.5: Kubernetes Manifests
- Create k8s deployment YAML files
- StatefulSets for databases
- ConfigMaps for application config
- Helm charts for packaging

**Status**: ⏳ Pending

---

## 🚀 IMMEDIATE NEXT STEPS (THIS SESSION)

### Priority 1️⃣ (Do First):
1. **Create docker-compose.yml update** with PostgreSQL, MongoDB, Redis ✅ (Ready to execute)
2. **Create init-postgres.sql script** ✅ (Ready to execute)
3. **Run docker-compose up -d** to start infrastructure
4. **Verify all containers are healthy**

### Priority 2️⃣ (Do After):
5. **Update service application.yml** files with DB/Kafka/Redis config
6. **Add Maven dependencies** for PostgreSQL, MongoDB, Redis
7. **Run Maven build** to verify dependencies
8. **Test database connectivity** from services

### Priority 3️⃣ (Do Next):
9. Create PostgreSQL schema migration scripts
10. Implement Domain Events and Outbox Pattern
11. Create read-model-updater module
12. Implement CQRS flow end-to-end

---

## 📈 Success Criteria

| Phase | Criteria | Status |
|-------|----------|--------|
| **Phase 1** | All modules build ✅ | ✅ Complete |
| **Phase 2** | Docker stack running, all services healthy | ⏳ In Progress |
| **Phase 3** | DB schemas created, migrations working | ⏳ Next |
| **Phase 4** | Events flowing through system | ⏳ Next |
| **Phase 5** | Read models updated in MongoDB | ⏳ Next |
| **Phase 6** | Saga pattern handles distributed txns | ⏳ Next |
| **Phase 7** | Metrics/traces visible in dashboards | ⏳ Next |
| **Phase 8** | End-to-end tests passing, CI/CD working | ⏳ Next |

---

## 💡 Key Learning Outcomes (By End)

✅ **Microservices Architecture**: Multiple independent services with clear boundaries  
✅ **Event-Driven Design**: Loose coupling via Kafka  
✅ **CQRS Pattern**: Separated read/write optimizations  
✅ **Eventual Consistency**: System consistency model without strong ACID across services  
✅ **Distributed Transactions**: Saga pattern for multi-service coordination  
✅ **Data Persistence**: PostgreSQL (write), MongoDB (read), Redis (cache/locks)  
✅ **Resilience**: Circuit breaker, retry, idempotency, error handling  
✅ **Observability**: Tracing, metrics, logs, health checks  
✅ **Production-Ready Patterns**: Migrations, testing, CI/CD, deployment  

---

## 📚 References

- **Event Sourcing**: https://martinfowler.com/eaaDev/EventSourcing.html
- **CQRS**: https://martinfowler.com/bliki/CQRS.html
- **Outbox Pattern**: https://debezium.io/blog/2021/02/17/reliable-microservices-data-exchange-with-the-outbox-pattern/
- **Saga Pattern**: https://microservices.io/patterns/data/saga.html
- **Eventual Consistency**: https://www.allthingsdistributed.com/2008/12/eventually_consistent.html

---

**Next: Execute Phase 2 Tasks 2.1-2.5** 🚀

