# Senior Technical Architect interview - PayCraft Platform - Application Overview

## ✅ Current Status

### Services Running:
1. **Service Registry (Eureka)** - http://localhost:8761 - ✅ RUNNING
2. **Payment Service** - http://localhost:8081 - ✅ RUNNING
   - Health Check: http://localhost:8081/actuator/health
   - H2 Console: http://localhost:8081/h2-console

### Services Not Started (require Kafka):
3. **Notification Service** - Port 8082 - ⚠️ Requires Kafka
4. **Audit Service** - Port 8083 - ⚠️ Requires Kafka
5. **API Gateway** - Port 8080 - 🔄 Can start without Kafka

### Infrastructure Status:
- **Kafka** (Port 9092) - ❌ Not Available (Docker not installed)
- **Kafka UI** (Port 8090) - ❌ Not Available
- **Zipkin** (Port 9411) - ❌ Not Available
- **Tracing** - ⚠️ Disabled (Zipkin dependency missing)

---

## 🏗️ Architecture Overview

This is a **Spring Boot microservices** platform demonstrating:
- Event-driven architecture with Kafka
- Service discovery with Eureka
- API Gateway pattern
- Distributed tracing (when enabled)
- Circuit breaker patterns
- Asynchronous event processing

### Microservices:

#### 1. **Service Registry (Eureka Server)** 
   - **Port**: 8761
   - **Purpose**: Service discovery for microservices
   - **Dashboard**: http://localhost:8761
   - **Status**: ✅ Running

#### 2. **Payment Service** (Producer)
   - **Port**: 8081
   - **Purpose**: Core payment processing API
   - **Technology**: 
     - Spring Boot REST API
     - H2 In-memory Database
     - Kafka Producer (publishes payment events)
     - Eureka Client
   - **Endpoints**:
     - `POST /api/v1/payments` - Create payment
     - `POST /api/v1/payments/{id}/process` - Process payment
     - `GET /api/v1/payments/{id}` - Get payment
     - `GET /actuator/health` - Health check
   - **Database**: H2 Console at http://localhost:8081/h2-console
     - URL: `jdbc:h2:mem:paymentdb`
     - Username: `sa`
     - Password: (empty)
   - **Status**: ✅ Running

#### 3. **Notification Service** (Consumer)
   - **Port**: 8082
   - **Purpose**: Consume payment events and send notifications
   - **Technology**:
     - Kafka Consumer (consumes from `payment-events` topic)
     - H2 Database (stores notification history)
     - Email/SMS/Push notification simulation
   - **Consumer Group**: `notification-group`
   - **Status**: ⚠️ Requires Kafka to run

#### 4. **Audit Service** (Consumer)
   - **Port**: 8083
   - **Purpose**: Consume payment events for compliance/audit trail
   - **Technology**:
     - Kafka Consumer (consumes from `payment-events` topic)
     - H2 Database (stores audit logs)
     - Idempotent consumer (deduplication by eventId)
   - **Consumer Group**: `audit-group`
   - **Endpoints**:
     - `GET /api/v1/audit/payment/{paymentId}` - Get audit trail
   - **Status**: ⚠️ Requires Kafka to run

#### 5. **API Gateway** (Spring Cloud Gateway)
   - **Port**: 8080
   - **Purpose**: Single entry point for all services
   - **Features**:
     - Route forwarding to backend services
     - Circuit breaker with Resilience4j
     - Retry logic
     - CORS configuration
     - Load balancing (via Eureka)
   - **Routes**:
     - `/api/v1/payments/**` → Payment Service
     - `/api/v1/notifications/**` → Notification Service
     - `/api/v1/audit/**` → Audit Service
   - **Status**: 🔄 Can start (but limited without other services)

---

## 📊 Event Flow

```
┌──────────────────┐
│  Client Request  │
└────────┬─────────┘
         │
         ▼
┌─────────────────┐
│   API Gateway   │ (Port 8080)
│  (Load Balance) │
└────────┬────────┘
         │
         ▼
┌──────────────────────┐
│  Payment Service     │ (Port 8081)
│  • Creates Payment   │
│  • Stores in DB      │
│  • Publishes Event   │──────┐
└──────────────────────┘      │
                               │
                         [Kafka Topic]
                         payment-events
                               │
                    ┌──────────┴──────────┐
                    │                     │
                    ▼                     ▼
          ┌──────────────────┐  ┌──────────────────┐
          │  Notification Svc │  │   Audit Service  │
          │  (Port 8082)      │  │   (Port 8083)    │
          │  • Send Email     │  │  • Log Events    │
          │  • Send SMS       │  │  • Compliance    │
          │  • Push Notify    │  │  • Deduplication │
          └──────────────────┘  └──────────────────┘
```

---

## 🔧 Technology Stack

### Core Framework:
- **Spring Boot**: 3.2.5
- **Spring Cloud**: 2023.0.1
- **Java**: 17

### Service Discovery:
- **Netflix Eureka**: Service registry

### API Gateway:
- **Spring Cloud Gateway**: Routing, circuit breaker

### Messaging:
- **Apache Kafka**: Event streaming
  - Exactly-once semantics
  - Consumer groups for pub/sub
  - Dead Letter Topics (DLT)
  - Retry topics

### Database:
- **H2**: In-memory database (development)

### Observability:
- **Spring Boot Actuator**: Health checks, metrics
- **Micrometer**: Application metrics
- **OpenTelemetry + Zipkin**: Distributed tracing (disabled currently)

### Resilience:
- **Resilience4j**: Circuit breaker, retry patterns

### Testing:
- **JUnit**: Unit testing

---

## 📁 Project Structure

```
kafka_notifications/
├── common-lib/              # Shared DTOs, Events, Exceptions
│   └── src/main/java/com/paycraft/common/
│       ├── dto/            # PaymentRequest, PaymentResponse
│       ├── event/          # PaymentEvent, NotificationEvent
│       ├── exception/      # Custom exceptions
│       └── enums/          # PaymentStatus, NotificationType
│
├── service-registry/        # Eureka Server
├── payment-service/         # Payment API + Kafka Producer
├── notification-service/    # Kafka Consumer → Notifications
├── audit-service/           # Kafka Consumer → Audit Trail
├── api-gateway/             # Spring Cloud Gateway
├── docker-compose.yml       # Infrastructure (Kafka, Zipkin)
└── pom.xml                  # Parent POM
```

---

## 🚀 How to Run the Application

### Prerequisites:
- ✅ Java 17 (installed)
- ✅ Maven 3.8+ (available)
- ❌ Docker (not available on this system)

### Current Working Setup (Without Docker):

#### Step 1: Build the Project
```powershell
$env:JAVA_HOME="C:\Program Files\Microsoft\jdk-17.0.19.10-hotspot"
cd C:\D\kafka_notifications
mvn clean install -DskipTests
```

#### Step 2: Start Services in Order

**Terminal 1 - Service Registry:**
```powershell
$env:JAVA_HOME="C:\Program Files\Microsoft\jdk-17.0.19.10-hotspot"
cd C:\D\kafka_notifications\service-registry
mvn spring-boot:run
```

**Terminal 2 - Payment Service:**
```powershell
$env:JAVA_HOME="C:\Program Files\Microsoft\jdk-17.0.19.10-hotspot"
cd C:\D\kafka_notifications\payment-service
mvn spring-boot:run
```

**Terminal 3 - API Gateway (Optional):**
```powershell
$env:JAVA_HOME="C:\Program Files\Microsoft\jdk-17.0.19.10-hotspot"
cd C:\D\kafka_notifications\api-gateway
mvn spring-boot:run
```

### To Run Full Application (Requires Docker):

#### Step 1: Start Infrastructure
```bash
docker compose up -d
```
This starts: Kafka, Kafka UI, Zipkin

#### Step 2: Start All Services
Follow steps above, plus start notification-service and audit-service

---

## 🧪 Testing the Application

### Test Payment Service (Direct):

#### 1. Create a Payment:
```powershell
curl.exe -X POST http://localhost:8081/api/v1/payments `
  -H "Content-Type: application/json" `
  -H "X-Idempotency-Key: test-key-001" `
  -d '{
    "payerId": "user-123",
    "payeeId": "merchant-456",
    "amount": 99.99,
    "currency": "USD",
    "paymentMethod": "CREDIT_CARD",
    "description": "Test payment"
  }'
```

#### 2. Get Payment:
```powershell
curl.exe http://localhost:8081/api/v1/payments/{paymentId}
```

#### 3. Process Payment:
```powershell
curl.exe -X POST http://localhost:8081/api/v1/payments/{paymentId}/process
```

#### 4. Health Check:
```powershell
curl.exe http://localhost:8081/actuator/health
```

### Test via API Gateway (when running):
Replace port 8081 with 8080 in above commands.

---

## 🔍 Key Features Demonstrated

### 1. **Kafka Event-Driven Architecture**
   - Producer-consumer pattern
   - Multiple consumers (notification + audit) from same topic
   - Consumer groups for scalability
   - Exactly-once semantics
   - Idempotent consumers
   - Dead Letter Topics (DLT)

### 2. **Microservices Patterns**
   - Service discovery with Eureka
   - API Gateway for routing
   - Circuit breaker for fault tolerance
   - Retry mechanisms
   - Health checks and monitoring

### 3. **Spring Boot Best Practices**
   - Multi-module Maven project
   - Bean validation
   - JPA/Hibernate with H2
   - RESTful API design
   - Global exception handling
   - Actuator for monitoring

### 4. **Resilience Patterns**
   - Circuit Breaker (Resilience4j)
   - Retry with exponential backoff
   - Timeout handling
   - Fallback mechanisms

---

## ⚠️ Known Issues & Fixes

### Issue 1: Zipkin Dependency Missing ✅ FIXED
**Error**: `NoClassDefFoundError: zipkin2/reporter/BytesEncoder`  
**Fix**: Disabled tracing in all `application.yml` files:
```yaml
management:
  tracing:
    enabled: false
```

### Issue 2: Docker Not Available
**Impact**: Cannot run Kafka, Zipkin  
**Workaround**: Payment and Gateway services work without Kafka  
**Solution**: Install Docker Desktop or use embedded Kafka for testing

### Issue 3: Port Conflicts
**Error**: "Port already in use"  
**Fix**: Kill existing processes:
```powershell
Get-NetTCPConnection -State Listen | 
  Where-Object { $_.LocalPort -in @(8761, 8081) } | 
  ForEach-Object { Stop-Process -Id $_.OwningProcess -Force }
```

---

## 📚 Learning Resources

### Interview Focus Areas:

#### Spring Boot Microservices:
- Multi-module Maven projects
- RESTful API design
- Service discovery (Eureka)
- API Gateway patterns
- Circuit breakers
- Health checks & monitoring

#### Apache Kafka Deep Dive:
- Producer configuration (acks, idempotence)
- Consumer groups (pub/sub pattern)
- Manual offset commit
- Error handling & DLT
- Exactly-once semantics
- Message keys for ordering

#### Code Locations:
- **Kafka Producer**: `payment-service/src/main/java/.../producer/PaymentEventProducer.java`
- **Kafka Consumer**: `notification-service/src/main/java/.../consumer/PaymentEventConsumer.java`
- **Kafka Config**: `payment-service/src/main/java/.../config/KafkaProducerConfig.java`
- **Controller**: `payment-service/src/main/java/.../controller/PaymentController.java`
- **Gateway Routes**: `api-gateway/src/main/resources/application.yml`

---

## 🎯 Next Steps

### To Complete Setup:
1. ✅ Install Docker Desktop
2. ✅ Run `docker compose up -d` to start Kafka
3. ✅ Start notification-service and audit-service
4. ✅ Test end-to-end flow

### To Enable Tracing:
1. Add Zipkin reporter dependency to POMs
2. Re-enable tracing in application.yml
3. Verify traces in Zipkin UI (http://localhost:9411)

### To Test Kafka Flow:
1. Create payment via API
2. Check Kafka UI for events (http://localhost:8090)
3. Verify notification logs
4. Verify audit logs
5. Check DLT for failed messages

---

## 🌐 Useful URLs

| Service | URL | Status |
|---------|-----|--------|
| Eureka Dashboard | http://localhost:8761 | ✅ Running |
| Payment Service | http://localhost:8081 | ✅ Running |
| Payment Health | http://localhost:8081/actuator/health | ✅ Working |
| H2 Console (Payment) | http://localhost:8081/h2-console | ✅ Available |
| API Gateway | http://localhost:8080 | 🔄 Can start |
| Kafka UI | http://localhost:8090 | ❌ Requires Docker |
| Zipkin | http://localhost:9411 | ❌ Requires Docker |

---

## 💡 Architecture Insights

### Why Kafka?
- **Decoupling**: Services don't need direct communication
- **Scalability**: Add consumers without changing producers
- **Reliability**: Messages persisted, guaranteed delivery
- **Replay**: Reprocess events from any point

### Why Multiple Consumers?
- **Pub/Sub Pattern**: One event → Multiple actions
- **Separation of Concerns**: Notification ≠ Audit
- **Independent Scaling**: Scale each consumer separately

### Why Eureka?
- **Dynamic Discovery**: Services find each other automatically
- **Load Balancing**: Distribute requests across instances
- **Health Checks**: Remove unhealthy instances
- **No Hardcoded IPs**: Configuration-free client setup

### Why API Gateway?
- **Single Entry Point**: Simplifies client logic
- **Cross-Cutting Concerns**: Auth, logging, rate limiting
- **Circuit Breaking**: Protect backend services
- **Protocol Translation**: REST → gRPC, etc.

---

## 🔐 Security Considerations (Production)

This is a **development/demo** setup. For production:
- ✅ Add OAuth2/JWT authentication
- ✅ Enable HTTPS/TLS
- ✅ Secure Kafka with SASL/SSL
- ✅ Use PostgreSQL instead of H2
- ✅ Implement API rate limiting
- ✅ Add input validation & sanitization
- ✅ Enable Spring Security
- ✅ Use secrets management (Vault, etc.)

---

*Last Updated: June 18, 2026*
*Status: Development Environment - Partially Running*

