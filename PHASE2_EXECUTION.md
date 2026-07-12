# Senior Technical Architect interview - 🚀 Phase 2 Execution Guide - Infrastructure Stack Enhancement

**Status**: Ready to Execute  
**Objective**: Start Docker infrastructure (PostgreSQL, MongoDB, Redis, Kafka)  
**Time Estimate**: 5-10 minutes

---

## ✅ Completed Tasks

- [x] Created `SCALABILITY_ROADMAP.md` (comprehensive 8-phase plan)
- [x] Created `scripts/init-postgres.sql` (database initialization)
- [x] Updated `docker-compose.yml` (added PostgreSQL, MongoDB, Redis, networking)

---

## 📋 Remaining Tasks for Phase 2

### Task 2.4: Update Service Configuration Files ⏳

Update each microservice's `application.yml` to connect to PostgreSQL, Kafka, Redis, and MongoDB.

**Files to update** (in order):

#### 1️⃣ `payment-service/src/main/resources/application.yml`

Replace with:
```yaml
spring:
  application:
    name: payment-service
    
  datasource:
    url: jdbc:postgresql://localhost:5432/payment_service
    username: paycraft
    password: paycraft123
    driver-class-name: org.postgresql.Driver
    hikari:
      maximum-pool-size: 10
      minimum-idle: 5
      
  jpa:
    hibernate:
      ddl-auto: validate
    properties:
      hibernate:
        dialect: org.hibernate.dialect.PostgreSQL15Dialect
        format_sql: true
        jdbc:
          batch_size: 20
          fetch_size: 50
        
  kafka:
    bootstrap-servers: localhost:9092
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
      group-id: payment-service
      key-deserializer: org.apache.kafka.common.serialization.StringDeserializer
      value-deserializer: org.springframework.kafka.support.serializer.JsonDeserializer
      properties:
        isolation.level: read_committed
        max.poll.records: 100
        session.timeout.ms: 30000
        heartbeat.interval.ms: 10000
        spring.json.trusted.packages: "*"
        
  redis:
    host: localhost
    port: 6379
    timeout: 2000ms
    jedis:
      pool:
        max-active: 20
        max-idle: 10
        min-idle: 5

server:
  port: 8081
  servlet:
    context-path: /api/v1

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
    enabled: false  # Will enable in Phase 7 after fixing Zipkin dependency

logging:
  level:
    com.paycraft: DEBUG
    org.springframework.kafka: INFO
    org.hibernate: INFO
```

#### 2️⃣ `notification-service/src/main/resources/application.yml`

Replace with:
```yaml
spring:
  application:
    name: notification-service
    
  datasource:
    url: jdbc:postgresql://localhost:5432/notification_service
    username: paycraft
    password: paycraft123
    driver-class-name: org.postgresql.Driver
    
  jpa:
    hibernate:
      ddl-auto: validate
    properties:
      hibernate:
        dialect: org.hibernate.dialect.PostgreSQL15Dialect
        
  kafka:
    bootstrap-servers: localhost:9092
    consumer:
      group-id: notification-service
      key-deserializer: org.apache.kafka.common.serialization.StringDeserializer
      value-deserializer: org.springframework.kafka.support.serializer.JsonDeserializer
      properties:
        isolation.level: read_committed
        spring.json.trusted.packages: "*"

server:
  port: 8082

management:
  endpoints:
    web:
      exposure:
        include: health,info,metrics
  tracing:
    enabled: false

logging:
  level:
    com.paycraft: DEBUG
    org.springframework.kafka: INFO
```

#### 3️⃣ `audit-service/src/main/resources/application.yml`

Replace with:
```yaml
spring:
  application:
    name: audit-service
    
  datasource:
    url: jdbc:postgresql://localhost:5432/audit_service
    username: paycraft
    password: paycraft123
    driver-class-name: org.postgresql.Driver
    
  jpa:
    hibernate:
      ddl-auto: validate
    properties:
      hibernate:
        dialect: org.hibernate.dialect.PostgreSQL15Dialect
        
  kafka:
    bootstrap-servers: localhost:9092
    consumer:
      group-id: audit-service
      key-deserializer: org.apache.kafka.common.serialization.StringDeserializer
      value-deserializer: org.springframework.kafka.support.serializer.JsonDeserializer
      properties:
        isolation.level: read_committed
        spring.json.trusted.packages: "*"

server:
  port: 8083

management:
  endpoints:
    web:
      exposure:
        include: health,info,metrics
  tracing:
    enabled: false

logging:
  level:
    com.paycraft: DEBUG
    org.springframework.kafka: INFO
```

#### 4️⃣ `api-gateway/src/main/resources/application.yml`

Ensure it has:
```yaml
spring:
  application:
    name: api-gateway
    
  cloud:
    gateway:
      routes:
        - id: payment-service
          uri: http://localhost:8081/api/v1
          predicates:
            - Path=/api/v1/payments/**
          filters:
            - RewritePath=/api/v1/(?<segment>.*), /$\{segment}
            
        - id: notification-service
          uri: http://localhost:8082/api/v1
          predicates:
            - Path=/api/v1/notifications/**
            
        - id: audit-service
          uri: http://localhost:8083/api/v1
          predicates:
            - Path=/api/v1/audit/**

server:
  port: 8080

management:
  endpoints:
    web:
      exposure:
        include: health,info
  tracing:
    enabled: false

logging:
  level:
    org.springframework.cloud.gateway: DEBUG
```

---

### Task 2.5: Add Maven Dependencies ⏳

Update each service's `pom.xml` to include:

**Add to all services** (inside `<dependencies>` block):

```xml
<!-- PostgreSQL -->
<dependency>
  <groupId>org.postgresql</groupId>
  <artifactId>postgresql</artifactId>
  <version>42.7.3</version>
  <scope>runtime</scope>
</dependency>

<!-- Spring Data JPA -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-data-jpa</artifactId>
</dependency>

<!-- Spring Data Redis -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-data-redis</artifactId>
</dependency>

<!-- Lettuce -->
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
```

**Add to read-model-updater module only** (when created):

```xml
<!-- Spring Data MongoDB -->
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-data-mongodb</artifactId>
</dependency>

<!-- MongoDB Java Driver -->
<dependency>
  <groupId>org.mongodb</groupId>
  <artifactId>mongodb-driver-sync</artifactId>
</dependency>
```

---

## 🚀 Step-by-Step Execution

### Step 1: Verify Files are in Place

```powershell
# Senior Technical Architect interview - Check that init script exists
Test-Path "C:\D\kafka_notifications\scripts\init-postgres.sql"

# Senior Technical Architect interview - Check that roadmap exists
Test-Path "C:\D\kafka_notifications\SCALABILITY_ROADMAP.md"

# Senior Technical Architect interview - Check that docker-compose has been updated
Get-Content "C:\D\kafka_notifications\docker-compose.yml" | Select-String "postgres" | Measure-Object
```

Expected: All three should return True / should find "postgres" in docker-compose

### Step 2: Start Docker Infrastructure

```powershell
# Senior Technical Architect interview - Navigate to project root
cd C:\D\kafka_notifications

# Senior Technical Architect interview - Start all containers in detached mode
docker-compose up -d

# Senior Technical Architect interview - Wait 30 seconds for services to start
Start-Sleep -Seconds 30

# Senior Technical Architect interview - Check status of all containers
docker-compose ps

# Senior Technical Architect interview - View logs (optional - to debug)
docker-compose logs -f postgres
docker-compose logs -f mongo
docker-compose logs -f redis
docker-compose logs -f kafka
```

**Expected output** of `docker-compose ps`:
```
NAME                    STATUS          PORTS
paycraft-kafka          Up (healthy)    0.0.0.0:9092->9092/tcp
paycraft-kafka-ui       Up              0.0.0.0:8090->8080/tcp
paycraft-zipkin         Up              0.0.0.0:9411->9411/tcp
paycraft-postgres       Up (healthy)    0.0.0.0:5432->5432/tcp
paycraft-postgres-replica Up            0.0.0.0:5433->5432/tcp
paycraft-mongo          Up (healthy)    0.0.0.0:27017->27017/tcp
paycraft-redis          Up (healthy)    0.0.0.0:6379->6379/tcp
```

### Step 3: Verify Database Connectivity

Test PostgreSQL connection:
```powershell
# Senior Technical Architect interview - Using psql (if installed) or Docker
docker exec paycraft-postgres psql -U paycraft -d paycraft -c "SELECT datname FROM pg_database WHERE datname = 'payment_service';"

# Senior Technical Architect interview - Expected: payment_service
```

Test MongoDB connection:
```powershell
docker exec paycraft-mongo mongosh -u admin -p admin123 --eval "db.adminCommand('ping')"

# Senior Technical Architect interview - Expected: { ok: 1 }
```

Test Redis connection:
```powershell
docker exec paycraft-redis redis-cli ping

# Senior Technical Architect interview - Expected: PONG
```

### Step 4: Update Service Configuration Files

Use your IDE or text editor to update the 4 `application.yml` files listed above.

**Time estimate**: 10-15 minutes

### Step 5: Update Maven Dependencies

Add the PostgreSQL, Redis, JPA, and Resilience4j dependencies to each service's `pom.xml`.

**Time estimate**: 5 minutes

### Step 6: Build the Project

```powershell
cd C:\D\kafka_notifications

# Senior Technical Architect interview - Set JAVA_HOME if not already set
$env:JAVA_HOME = 'C:\Program Files\Microsoft\jdk-17.0.19.10-hotspot'  # Adjust path as needed

# Senior Technical Architect interview - Build all modules
mvn clean install -DskipTests -T1C

# Senior Technical Architect interview - Expected: All modules compile successfully
# Senior Technical Architect interview - Look for: BUILD SUCCESS
```

**Time estimate**: 2-3 minutes

### Step 7: Test Database Connectivity from Java

```powershell
# Senior Technical Architect interview - Terminal 1: Start payment service
cd C:\D\kafka_notifications\payment-service
mvn spring-boot:run

# Senior Technical Architect interview - Terminal 2: Test connectivity (after payment service starts)
curl http://localhost:8081/actuator/health

# Senior Technical Architect interview - Expected response:
# Senior Technical Architect interview - {
# Senior Technical Architect interview - "status": "UP",
# Senior Technical Architect interview - "components": {
# Senior Technical Architect interview - "db": { "status": "UP" },
# Senior Technical Architect interview - "kafka": { "status": "UP" },
# Senior Technical Architect interview - "redis": { "status": "UP" }
# Senior Technical Architect interview - }
# Senior Technical Architect interview - }
```

---

## 📊 Phase 2 Completion Checklist

Once all steps above are complete, check off:

- [ ] `SCALABILITY_ROADMAP.md` created and reviewed
- [ ] `scripts/init-postgres.sql` created
- [ ] `docker-compose.yml` updated with PostgreSQL, MongoDB, Redis
- [ ] All 4 `application.yml` files updated with database/Kafka/Redis config
- [ ] Maven dependencies added to all service `pom.xml` files
- [ ] Docker containers running and healthy
- [ ] `mvn clean install` builds successfully
- [ ] Payment service connects to PostgreSQL
- [ ] Actuator health check shows all components UP

---

## 🎯 Next Phase (Phase 3)

Once Phase 2 is complete, proceed to **Phase 3: Database Schema & Migrations**

Check the `SCALABILITY_ROADMAP.md` for Phase 3 details.

---

## 🆘 Troubleshooting

### Docker not found
```
Error: docker: command not found
```
**Solution**: Install Docker Desktop from https://www.docker.com/products/docker-desktop

### Port already in use
```
Error: bind: address already in use
```
**Solution**:
```powershell
# Senior Technical Architect interview - Kill process on specific port (e.g., 5432)
Get-NetTCPConnection -LocalPort 5432 | Stop-Process -Id {$_.OwningProcess} -Force
```

### PostgreSQL not initializing
```
Error: psql: could not connect to server
```
**Solution**:
```powershell
# Senior Technical Architect interview - Check logs
docker-compose logs postgres

# Senior Technical Architect interview - Restart container
docker-compose restart postgres
```

### Java compilation errors
```
Error: error: package org.postgresql does not exist
```
**Solution**: Ensure you added the PostgreSQL dependency to pom.xml and ran `mvn clean install`

---

**Estimated Total Time for Phase 2**: 30-45 minutes

**Start Phase 2 when ready! 🚀**

