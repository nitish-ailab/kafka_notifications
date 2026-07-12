# Senior Technical Architect interview - PayCraft Platform - Quick Start Guide

## 🚀 Currently Running

- ✅ **Service Registry (Eureka)**: http://localhost:8761
- ✅ **Payment Service**: http://localhost:8081

## 📊 Application Status Summary

```
┌──────────────────────────────────────────────────┐
│  PayCraft Platform - Microservices Status        │
├──────────────────────────────────────────────────┤
│  ✅ Service Registry (Eureka) - Port 8761        │
│  ✅ Payment Service           - Port 8081        │
│  ⚠️  Notification Service     - Port 8082        │
│  ⚠️  Audit Service            - Port 8083        │
│  🔄 API Gateway              - Port 8080         │
│                                                   │
│  ❌ Kafka                     - Port 9092        │
│  ❌ Kafka UI                  - Port 8090        │
│  ❌ Zipkin                    - Port 9411        │
└──────────────────────────────────────────────────┘

Legend:
✅ Running   ⚠️ Needs Kafka   🔄 Can Start   ❌ Not Available
```

## 🎯 What Was Done

### Issues Fixed:
1. **Zipkin Dependency Error** - Disabled tracing to avoid missing dependency
2. **Port Conflicts** - Cleared ports 8761, 8081
3. **Build Issues** - Successfully compiled all 7 modules
4. **Startup Sequence** - Started services in correct order

### Changes Made:
- **payment-service/application.yml**: Added `management.tracing.enabled: false`
- **notification-service/application.yml**: Added `management.tracing.enabled: false`
- **audit-service/application.yml**: Added `management.tracing.enabled: false`
- **api-gateway/application.yml**: Added `management.tracing.enabled: false`

## 🔧 Quick Commands

### Check Running Services
```powershell
Get-NetTCPConnection -State Listen | 
  Where-Object { $_.LocalPort -in @(8761, 8081, 8082, 8083, 8080) } | 
  Select-Object LocalPort, State | 
  Sort-Object LocalPort
```

### Kill All Services
```powershell
Get-NetTCPConnection -State Listen | 
  Where-Object { $_.LocalPort -in @(8761, 8081, 8082, 8083, 8080) } | 
  ForEach-Object { Stop-Process -Id $_.OwningProcess -Force -ErrorAction SilentlyContinue }
```

### Health Check
```powershell
curl.exe http://localhost:8081/actuator/health
```

### View Eureka Dashboard
```powershell
Start-Process "http://localhost:8761"
```

## 🧪 Testing (Current Capabilities)

### Without Kafka (Current Setup):

#### 1. Health Check
```powershell
curl.exe http://localhost:8081/actuator/health
```
Expected: `{"status":"UP",...}`

#### 2. Check H2 Database
Open browser: http://localhost:8081/h2-console
- **JDBC URL**: `jdbc:h2:mem:paymentdb`
- **Username**: `sa`
- **Password**: (empty)

#### 3. Check Eureka Dashboard
Open browser: http://localhost:8761
- Should see PAYMENT-SERVICE registered

### With Kafka (When Docker is Available):

#### Install Docker Desktop
1. Download: https://www.docker.com/products/docker-desktop
2. Install and restart
3. Run: `docker compose up -d`

#### Start Remaining Services
```powershell
# Senior Technical Architect interview - Terminal 3
cd C:\D\kafka_notifications\notification-service
mvn spring-boot:run

# Senior Technical Architect interview - Terminal 4  
cd C:\D\kafka_notifications\audit-service
mvn spring-boot:run

# Senior Technical Architect interview - Terminal 5
cd C:\D\kafka_notifications\api-gateway
mvn spring-boot:run
```

#### Test Full Flow
```powershell
# Senior Technical Architect interview - Create payment
Invoke-RestMethod -Method POST -Uri "http://localhost:8080/api/v1/payments" `
  -ContentType "application/json" `
  -Headers @{"X-Idempotency-Key"="test-001"} `
  -Body '{"payerId":"user-123","payeeId":"merchant-456","amount":99.99,"currency":"USD","paymentMethod":"CREDIT_CARD","description":"Test"}'

# Senior Technical Architect interview - Check Kafka UI
Start-Process "http://localhost:8090"

# Senior Technical Architect interview - Check Zipkin traces
Start-Process "http://localhost:9411"
```

## 📝 Architecture Understanding

### What We Learned:

#### 1. **Microservices Pattern**
- Each service has its own database (H2)
- Services communicate via Kafka events
- Service discovery via Eureka
- API Gateway as single entry point

#### 2. **Event-Driven Architecture**
```
Payment Service (Producer)
    → Publishes to Kafka Topic
        → Notification Service (Consumer)
        → Audit Service (Consumer)
```

#### 3. **Technology Stack**
- **Spring Boot 3.2.5** - Core framework
- **Spring Cloud 2023.0.1** - Microservices tools
- **Kafka** - Event streaming (not running)
- **Eureka** - Service discovery (running)
- **H2** - In-memory database (running)
- **Resilience4j** - Circuit breaker

#### 4. **Key Patterns**
- Service Discovery
- API Gateway
- Event Sourcing
- CQRS (separation of reads/writes)
- Circuit Breaker
- Saga Pattern (for distributed transactions)

## 📂 Project Structure Deep Dive

```
kafka_notifications/
│
├── common-lib/                    # Shared code
│   └── src/main/java/com/paycraft/common/
│       ├── dto/                   # Data Transfer Objects
│       │   ├── PaymentRequest.java
│       │   └── PaymentResponse.java
│       ├── event/                 # Kafka Events
│       │   ├── PaymentEvent.java
│       │   └── NotificationEvent.java
│       ├── exception/             # Custom Exceptions
│       └── enums/                 # Enums (Status, Type, etc.)
│
├── service-registry/              # Eureka Server ✅
│   ├── src/main/java/.../ServiceRegistryApplication.java
│   └── src/main/resources/application.yml
│
├── payment-service/               # Payment API ✅
│   ├── src/main/java/.../
│   │   ├── controller/           # REST Controllers
│   │   │   └── PaymentController.java
│   │   ├── service/              # Business Logic
│   │   │   └── PaymentService.java
│   │   ├── repository/           # Data Access
│   │   │   └── PaymentRepository.java
│   │   ├── entity/               # JPA Entities
│   │   │   └── Payment.java
│   │   ├── producer/             # Kafka Producer
│   │   │   └── PaymentEventProducer.java
│   │   └── config/               # Configuration
│   │       ├── KafkaProducerConfig.java
│   │       └── KafkaTopicConfig.java
│   └── src/main/resources/application.yml
│
├── notification-service/          # Kafka Consumer ⚠️
│   ├── src/main/java/.../
│   │   ├── consumer/             # Kafka Consumer
│   │   │   └── PaymentEventConsumer.java
│   │   ├── service/              # Notification Logic
│   │   │   └── NotificationService.java
│   │   ├── repository/
│   │   └── config/
│   └── src/main/resources/application.yml
│
├── audit-service/                 # Kafka Consumer ⚠️
│   ├── src/main/java/.../
│   │   ├── consumer/             # Kafka Consumer
│   │   │   └── AuditEventConsumer.java
│   │   ├── service/              # Audit Logic
│   │   └── config/
│   └── src/main/resources/application.yml
│
├── api-gateway/                   # Spring Cloud Gateway 🔄
│   ├── src/main/java/.../
│   │   ├── ApiGatewayApplication.java
│   │   ├── config/
│   │   │   └── GatewayConfig.java
│   │   └── filter/               # Custom Filters
│   └── src/main/resources/application.yml
│
├── docker-compose.yml             # Infrastructure
├── pom.xml                        # Parent POM
├── README.md                      # Project README
├── APPLICATION_OVERVIEW.md        # This guide! ✨
└── QUICK_START.md                # Quick reference ✨
```

## 🎓 Key Code Locations

### Kafka Producer (Payment Service)
**File**: `payment-service/src/main/java/com/paycraft/payment/producer/PaymentEventProducer.java`
- Publishes payment events
- Exactly-once semantics
- Custom headers (correlationId, eventType)

### Kafka Consumer (Notification Service)
**File**: `notification-service/src/main/java/com/paycraft/notification/consumer/PaymentEventConsumer.java`
- Consumes payment events
- Manual offset commit
- Error handling with retry

### Kafka Configuration
**File**: `payment-service/src/main/java/com/paycraft/payment/config/KafkaProducerConfig.java`
- Producer settings
- Idempotence enabled
- Acks=all for reliability

### API Gateway Routes
**File**: `api-gateway/src/main/resources/application.yml`
- Route definitions
- Circuit breaker config
- Retry policies

### Payment Controller
**File**: `payment-service/src/main/java/com/paycraft/payment/controller/PaymentController.java`
- REST endpoints
- Bean validation
- Exception handling

## 🔍 Understanding the Code

### Payment Flow:

1. **Client** sends POST to `/api/v1/payments`
2. **PaymentController** validates request
3. **PaymentService** creates payment in database
4. **PaymentEventProducer** publishes to Kafka
5. **NotificationConsumer** receives event → sends notification
6. **AuditConsumer** receives event → logs audit trail

### Important Configurations:

#### Kafka Producer (application.yml):
```yaml
spring:
  kafka:
    bootstrap-servers: localhost:9092
    producer:
      key-serializer: StringSerializer
      value-serializer: JsonSerializer
      properties:
        enable.idempotence: true
        acks: all
```

#### Kafka Consumer (application.yml):
```yaml
spring:
  kafka:
    bootstrap-servers: localhost:9092
    consumer:
      group-id: notification-group
      enable-auto-commit: false
      properties:
        isolation.level: read_committed
```

#### Eureka Client (application.yml):
```yaml
eureka:
  client:
    service-url:
      defaultZone: http://localhost:8761/eureka/
    register-with-eureka: true
```

## 🐛 Common Issues & Solutions

### Issue: "Port already in use"
**Solution**:
```powershell
# Senior Technical Architect interview - Find process
Get-NetTCPConnection -LocalPort 8081 | Select-Object OwningProcess
# Senior Technical Architect interview - Kill it
Stop-Process -Id <PID> -Force
```

### Issue: "JAVA_HOME not set"
**Solution**:
```powershell
$env:JAVA_HOME="C:\Program Files\Microsoft\jdk-17.0.19.10-hotspot"
```

### Issue: "Cannot connect to Kafka"
**Expected** - Kafka not running. Services will log warnings but continue.
**Solution**: Install Docker and run `docker compose up -d`

### Issue: "Eureka not found"
**Check**: Is service-registry running on 8761?
```powershell
curl.exe http://localhost:8761
```

## 📚 Next Learning Steps

1. **Study Kafka**:
   - Read `KafkaProducerConfig.java`
   - Understand acks, idempotence
   - Learn about consumer groups

2. **Study Microservices**:
   - How Eureka works
   - API Gateway patterns
   - Circuit breaker usage

3. **Study Spring Boot**:
   - Auto-configuration
   - Actuator endpoints
   - Profile management

4. **Practice**:
   - Add a new endpoint
   - Create a new event type
   - Add a third consumer

## 🎯 What to Tell Interviewers

"I've worked with a microservices architecture using Spring Boot and Kafka. The system had:
- **Service discovery** with Eureka for dynamic routing
- **Event-driven** communication via Kafka for loose coupling
- **API Gateway** for single entry point and circuit breaking
- **Exactly-once semantics** in Kafka for reliability
- **Pub/sub pattern** where multiple consumers process the same events
- **H2 database** per service following database-per-service pattern
- **Distributed tracing** with OpenTelemetry (when enabled)"

---

## 🌟 Summary

You now have:
- ✅ **Understanding** of microservices architecture
- ✅ **Working** payment service and service registry
- ✅ **Knowledge** of Kafka event-driven patterns
- ✅ **Experience** with Spring Boot and Spring Cloud
- ✅ **Practical** troubleshooting skills

Next step: **Install Docker** to run the full system with Kafka!

---

*Generated: June 18, 2026*
*Services Running: 2/5 (40%)*
*Status: Partial - Ready for Demo*

