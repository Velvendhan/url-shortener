# 🔗 URL Shortener Service — Production-Grade Spring Boot

A production-ready URL shortening service built with **Java 17**, **Spring Boot 3**, **PostgreSQL**, **Redis**, and **Apache Kafka**.

---

## 📐 Architecture

```
                          ┌────────────────────────────────────────────────────┐
                          │                   CLIENT / BROWSER                 │
                          └─────────────────┬──────────────────────────────────┘
                                            │  HTTP
                          ┌─────────────────▼──────────────────────────────────┐
                          │            LOAD BALANCER (nginx / ALB)             │
                          │              (horizontal scaling)                  │
                          └──────┬──────────────────────┬───────────────────────┘
                                 │                      │
               ┌─────────────────▼──────┐  ┌───────────▼────────────────┐
               │    Spring Boot App #1  │  │    Spring Boot App #2      │
               │  ┌──────────────────┐  │  │  ┌──────────────────────┐  │
               │  │  UrlController   │  │  │  │  AnalyticsController │  │
               │  │  POST /shorten   │  │  │  │  GET /analytics/{id} │  │
               │  │  GET /{code}     │  │  │  └──────────────────────┘  │
               │  └────────┬─────────┘  │  └───────────────────────────┘
               │           │            │
               │  ┌────────▼─────────┐  │
               │  │    UrlService    │  │
               │  │  RateLimiter     │  │
               │  └─┬──────────┬────┘  │
               └────┼──────────┼────────┘
                    │          │
          ┌─────────▼──┐   ┌───▼──────────┐    ┌──────────────────────────┐
          │   Redis    │   │  PostgreSQL  │    │       Apache Kafka        │
          │  (Cache)   │   │  (Primary)   │    │  Topic: click-events     │
          │  shortCode │   │  urls table  │    │  6 partitions            │
          │  → longUrl │   │  analytics   │◄───│  Kafka Consumer          │
          │  TTL: 24h  │   │  table       │    │  (writes analytics rows) │
          └────────────┘   └──────────────┘    └──────────────────────────┘
                                                         ▲
                                                  Kafka Producer
                                               (publishes on each click)
```

### Data Flow — Redirect (Happy Path)

```
Client → GET /abc1234
  → RateLimiterService.checkRateLimit(ip)  [Redis token bucket]
  → Redis GET "url:abc1234"
     ├─ HIT  → return longUrl  ──────────────────────────────┐
     └─ MISS → PostgreSQL SELECT → warm Redis → return longUrl┘
  → Kafka publish ClickEventMessage (async, non-blocking)
  → HTTP 302 Location: https://original-url.com
  → Kafka Consumer receives event → INSERT analytics row → ack offset
```

---

## 🗂️ Project Structure

```
url-shortener/
├── src/
│   ├── main/
│   │   ├── java/com/urlshortener/
│   │   │   ├── UrlShortenerApplication.java   # Entry point
│   │   │   ├── config/
│   │   │   │   ├── AppConfig.java             # Async + CORS
│   │   │   │   ├── KafkaConfig.java           # Producer + Consumer factories
│   │   │   │   └── RedisConfig.java           # Lettuce + CacheManager
│   │   │   ├── controller/
│   │   │   │   ├── UrlController.java         # POST /shorten, GET /{code}
│   │   │   │   └── AnalyticsController.java   # GET /analytics/{code}
│   │   │   ├── dto/
│   │   │   │   └── UrlDto.java                # All request/response DTOs
│   │   │   ├── entity/
│   │   │   │   ├── Url.java                   # urls JPA entity
│   │   │   │   └── Analytics.java             # analytics JPA entity
│   │   │   ├── exception/
│   │   │   │   ├── Exceptions.java            # Domain exception classes
│   │   │   │   └── GlobalExceptionHandler.java
│   │   │   ├── kafka/
│   │   │   │   ├── ClickEventMessage.java     # Kafka payload DTO
│   │   │   │   ├── ClickEventProducer.java    # Publishes click events
│   │   │   │   └── ClickEventConsumer.java    # Persists analytics rows
│   │   │   ├── repository/
│   │   │   │   ├── UrlRepository.java
│   │   │   │   └── AnalyticsRepository.java
│   │   │   └── service/
│   │   │       ├── UrlService.java            # Core business logic
│   │   │       ├── AnalyticsService.java
│   │   │       ├── ShortCodeGenerator.java    # Base62 code generation
│   │   │       └── RateLimiterService.java    # Token bucket per IP
│   │   └── resources/
│   │       ├── application.yml                # Main config
│   │       └── application-docker.yml         # Docker overrides
│   └── test/
│       └── java/com/urlshortener/
│           ├── controller/UrlControllerTest.java
│           └── service/
│               ├── UrlServiceTest.java
│               └── ShortCodeGeneratorTest.java
├── monitoring/
│   ├── prometheus.yml
│   └── grafana/provisioning/datasources/
├── docker-compose.yml
├── Dockerfile
├── init.sql                                   # Schema + indexes
└── pom.xml
```

---

## 🚀 Running Locally

### Prerequisites
- **Docker** ≥ 24 and **Docker Compose** ≥ 2.x
- **Java 17+** and **Maven 3.9+** (for local dev only)

---

### Option A — Full Docker Compose (Recommended)

```bash
# 1. Clone the repo
git clone <repo-url>
cd url-shortener

# 2. Build and start all services
docker-compose up --build -d

# 3. Verify everything is healthy
docker-compose ps

# 4. Tail application logs
docker-compose logs -f app

# 5. When the app is ready (check health):
curl http://localhost:8080/actuator/health
```

**Service ports:**

| Service    | Port  | URL                            |
|------------|-------|--------------------------------|
| App        | 8080  | http://localhost:8080          |
| PostgreSQL | 5432  | jdbc:postgresql://localhost:5432/urlshortener |
| Redis      | 6379  | redis://localhost:6379         |
| Kafka      | 9092  | localhost:9092                 |
| Prometheus | 9090  | http://localhost:9090          |
| Grafana    | 3000  | http://localhost:3000 (admin/admin) |

---

### Option B — Local Dev (services in Docker, app outside)

```bash
# 1. Start only infrastructure
docker-compose up postgres redis zookeeper kafka -d

# 2. Run the Spring Boot app
./mvnw spring-boot:run \
  -Dspring-boot.run.profiles=default \
  -Dspring-boot.run.jvmArguments="-DBASE_URL=http://localhost:8080"

# Or with plain Maven:
mvn spring-boot:run
```

---

## 📡 API Reference

### 1. Shorten a URL

```bash
curl -X POST http://localhost:8080/api/shorten \
  -H "Content-Type: application/json" \
  -d '{"url": "https://www.example.com/very/long/path?foo=bar&baz=qux"}'
```

**Response `201 Created`:**
```json
{
  "shortUrl":  "http://localhost:8080/Xk9mP2q",
  "shortCode": "Xk9mP2q",
  "longUrl":   "https://www.example.com/very/long/path?foo=bar&baz=qux",
  "createdAt": "2024-03-15T10:30:00Z",
  "expiresAt": null
}
```

---

### 2. Shorten with Custom Alias + TTL

```bash
curl -X POST http://localhost:8080/api/shorten \
  -H "Content-Type: application/json" \
  -d '{
    "url":         "https://mybrand.com/campaign",
    "customAlias": "spring-sale",
    "ttlSeconds":  604800
  }'
```

---

### 3. Redirect (visit short URL)

```bash
curl -v http://localhost:8080/Xk9mP2q
# HTTP/1.1 302 Found
# Location: https://www.example.com/very/long/path?foo=bar&baz=qux
```

---

### 4. Analytics

```bash
# Default: first 20 clicks
curl http://localhost:8080/api/analytics/Xk9mP2q

# Paginated
curl "http://localhost:8080/api/analytics/Xk9mP2q?page=0&size=50"
```

**Response `200 OK`:**
```json
{
  "shortCode":   "Xk9mP2q",
  "longUrl":     "https://www.example.com/...",
  "totalClicks": 1523,
  "createdAt":   "2024-03-15T10:30:00Z",
  "expiresAt":   null,
  "recentClicks": [
    {
      "clickedAt": "2024-03-15T11:05:42Z",
      "ipAddress": "203.0.113.1",
      "userAgent": "Mozilla/5.0 ...",
      "referer":   "https://twitter.com"
    }
  ],
  "page":        0,
  "pageSize":    20,
  "totalPages":  77
}
```

---

### 5. Health + Metrics

```bash
curl http://localhost:8080/actuator/health
curl http://localhost:8080/actuator/metrics
curl http://localhost:8080/actuator/prometheus
```

---

## 🧱 Database Schema

```sql
-- Short URL mappings
CREATE TABLE urls (
    id           BIGINT       PRIMARY KEY,
    short_code   VARCHAR(20)  UNIQUE NOT NULL,   -- "Xk9mP2q"
    long_url     VARCHAR(2048) NOT NULL,
    custom_alias VARCHAR(50)  UNIQUE,
    created_at   TIMESTAMPTZ  NOT NULL,
    expires_at   TIMESTAMPTZ,                    -- NULL = never expires
    click_count  BIGINT       NOT NULL DEFAULT 0 -- denormalised counter
);

-- One row per click event (written by Kafka consumer)
CREATE TABLE analytics (
    id          BIGINT      PRIMARY KEY,
    short_code  VARCHAR(20) NOT NULL,
    clicked_at  TIMESTAMPTZ NOT NULL,
    ip_address  VARCHAR(45),
    user_agent  VARCHAR(512),
    referer     VARCHAR(1024)
);
```

---

## ⚙️ Configuration Reference

| Property | Default | Description |
|---|---|---|
| `app.base-url` | `http://localhost:8080` | Prefix for generated short URLs |
| `app.cache.default-ttl-seconds` | `86400` | Redis TTL for cached URLs (seconds) |
| `app.rate-limit.capacity` | `100` | Token bucket capacity per IP |
| `app.rate-limit.refill-seconds` | `60` | Token refill window (seconds) |
| `app.kafka.topic.partitions` | `6` | Kafka partitions for click-events topic |
| `app.kafka.consumer.concurrency` | `3` | Kafka listener thread count |

All values can be overridden via environment variables (e.g. `APP_BASE_URL=https://sho.rt`).

---

## 🧪 Running Tests

```bash
# Unit tests only (no external services needed)
mvn test

# All tests including integration
mvn verify
```

---

## 📈 Scalability Design

### Horizontal Scaling
- Stateless app tier — add instances behind any load balancer
- Redis is the single shared cache — all instances read/write the same data
- Kafka consumer group auto-balances partitions across consumers

### High-Traffic Handling
| Bottleneck | Solution |
|---|---|
| Redirect latency | Redis cache serves in < 1ms; DB only on cold miss |
| Write throughput | Kafka decouples click ingestion from DB writes |
| DB connection pool | HikariCP pool-size=20 per instance; add read replicas |
| Short code uniqueness | 62⁷ = 3.5 trillion combinations + collision retry |
| Thundering herd | Cache warming on startup; TTL jitter (add in prod) |

### Production Checklist
- [ ] Set `spring.jpa.hibernate.ddl-auto=validate` and use Flyway migrations
- [ ] Set Kafka `replication-factor=3` (one per broker)
- [ ] Enable Redis Sentinel or Cluster for HA
- [ ] Add CDN in front of redirect endpoint for geographic distribution
- [ ] Switch `RateLimiterService` to Redis-backed Bucket4j for multi-instance limits
- [ ] Add dead-letter-topic for failed Kafka analytics events
- [ ] Enable HTTPS + HSTS

---

## 🛑 Stopping Services

```bash
# Stop and remove containers (keep volumes/data)
docker-compose down

# Stop and remove everything including data
docker-compose down -v --remove-orphans
```
