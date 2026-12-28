# URL Shortener

A RESTful URL-shortening service built with Java 25, Spring Boot 4.1.1, MongoDB, Redis, and Docker Compose. The service creates short codes, resolves redirects, tracks click counts, exposes API documentation, and publishes metrics.

## What you can do

- Create an HTTP or HTTPS short URL.
- Resolve a short code with an HTTP `302` redirect.
- Retrieve URL metadata and click count.
- Delete a URL.
- Monitor health and metrics through Spring Actuator.
- Run load and integration-style checks with k6.

## Architecture

The backend follows a domain-oriented, hexagonal-style structure:

```text
HTTP clients
    |
    v
REST controller + Bucket4j filter
    |
    v
Application service
    |
    +--> Domain models and repository service ports
    |
    +--> Redis cache port
             |
             v
          Redis

Application repository port
    |
    v
MongoDB repository adapter
    |
    v
MongoDB
```

The main packages are:

- `presentation`: REST endpoints, CORS configuration, and RFC 7807 problem responses.
- `application`: use cases and outbound port contracts.
- `domain`: short URL entities, value objects, repository contract, and code-generation contract.
- `infrastructure`: MongoDB, Redis, Bucket4j, and short-code implementations.

See [the architecture ADR](docs/adr/0001-system-architecture.md) for the full decision record.

## Technology

| Area | Technology |
| --- | --- |
| Runtime | Java 25, Eclipse Temurin |
| Framework | Spring Boot 4.1.1, Spring MVC |
| Persistence | MongoDB 7, Spring Data MongoDB |
| Cache | Redis 7, Spring Data Redis |
| Rate limiting | Bucket4j 8.10.1 with Redis |
| API documentation | SpringDoc OpenAPI 2.8.5 |
| Observability | Spring Actuator, Micrometer Prometheus registry |
| Monitoring | Prometheus 2.54.0, Grafana 11.2.0 |
| Build | Maven Wrapper |
| Containers | Docker Compose |
| Integration and Load testing | k6 |

## Prerequisites

- Docker Desktop or Docker Engine with Docker Compose.
- Java 25 for local Maven runs.
- k6 only when running the performance script locally.

Docker Compose is the recommended full-stack route. The Compose file also declares a frontend service that builds from `../../WebstormProjects/shortenerClient`; that repository is external and is not included here.

## Quick start with Docker Compose

From this repository:

```powershell
docker compose up --build
```

The declared services are:

| Service | Address |
| --- | --- |
| Backend | `http://localhost:8085` |
| Frontend | `http://localhost:4200` |
| Prometheus | `http://localhost:9090` |
| Grafana | `http://localhost:3000` |
| MongoDB | `localhost:27017` |
| Redis | `localhost:6379` |

Grafana uses `admin` / `admin` by default. The Compose file disables Grafana public signup.

To stop the stack:

```powershell
docker compose down
```

To remove Compose volumes and stored MongoDB/Grafana data:

```powershell
docker compose down -v
```

### Frontend sibling requirement

The Compose frontend build uses this relative path:

```text
parent/
|-- shortener/
`-- shortenerClient/
```

The external frontend repository must exist at `../shortenerClient` relative to this repository. For backend-only Compose startup:

```powershell
docker compose up --build -d backend mongodb redis prometheus grafana
```

## Backend-only local startup

Start MongoDB and Redis, then use the Maven Wrapper:

```powershell
docker compose up -d mongodb redis
./mvnw spring-boot:run
```

The application listens on port `8085`.

## API

Base URL: `http://localhost:8085`

### Create a short URL

```powershell
curl.exe -X POST http://localhost:8085/api/v1/urls `
  -H "Content-Type: application/json" `
  -d '{\"originalUrl\":\"https://example.com/page\"}'
```

Response: `201 Created`

```json
{
  "shortCode": "Ab12Cd3",
  "shortUrl": "http://localhost:8085/Ab12Cd3",
  "originalUrl": "https://example.com/page",
  "createdAt": "2026-12-28T12:00:00Z",
  "clickCount": 0
}
```

The command validates that `originalUrl` is nonblank, no longer than 2048 characters, and uses HTTP or HTTPS.

### Follow a redirect

```text
GET /Ab12Cd3
```

The response is `302 Found` with the original URL in the `Location` header. The redirect cache-control header prevents caching.

### Get URL statistics

```powershell
curl.exe http://localhost:8085/api/v1/urls/Ab12Cd3
```

Response: `200 OK` with the URL metadata and current click count.

### Delete a short URL

```powershell
curl.exe -X DELETE http://localhost:8085/api/v1/urls/Ab12Cd3
```

Response: `204 No Content`. A missing code returns `404 Not Found`.

## API and error responses

- Swagger UI: `http://localhost:8085/swagger-ui.html`
- OpenAPI JSON: `http://localhost:8085/api-docs`
- Health: `http://localhost:8085/actuator/health`
- Prometheus metrics: `http://localhost:8085/actuator/prometheus`

The REST advice returns RFC 7807 `ProblemDetail` bodies for domain, validation, missing-resource, and server errors. The rate-limit filter returns HTTP `429` and a JSON error body when the bucket is empty.

The filter applies a per-IP Redis-backed Bucket4j limit to application requests. `/actuator`, `/swagger`, `/api-docs`, and `/v3/api-docs` are excluded.

## Configuration

Defaults come from `src/main/resources/application.properties` and can be overridden by environment variables or Spring property sources.

| Property | Default | Purpose |
| --- | --- | --- |
| `server.port` | `8085` | HTTP server port |
| `app.base-url` | `http://localhost:8085` | Base URL returned in short URL responses |
| `app.short-code-length` | `7` | Random short-code length |
| `app.cache.ttl` | `24h` | Redis cache TTL |
| `spring.mongodb.uri` | `mongodb://localhost:27017/urlshortener` | MongoDB connection URI |
| `spring.data.mongodb.auto-index-creation` | `true` | Automatically creates indexed fields |
| `spring.data.redis.host` | `redis` | Redis host |
| `spring.data.redis.port` | `6379` | Redis port |
| `rate-limit.capacity` | `100` | Requests per configured bucket |
| `rate-limit.refill-tokens` | `100` | Tokens replenished by interval |
| `rate-limit.refill-duration` | `1m` | Refill interval |

Compose overrides MongoDB, Redis, and base URL values for container networking:

```yaml
SPRING_MONGODB_URI=mongodb://mongodb:27017/urlshortener
SPRING_DATA_REDIS_HOST=redis
SPRING_DATA_REDIS_PORT=6379
APP_BASE_URL=http://localhost:8085
```

Rate limits can be tuned through relaxed environment variables such as `RATE_LIMIT_CAPACITY`, `RATE_LIMIT_REFILL_TOKENS`, and `RATE_LIMIT_REFILL_DURATION`.

## Monitoring

Prometheus scrapes `backend:8085/actuator/prometheus` every 15 seconds. Grafana is provisioned with Prometheus as its default datasource at `http://prometheus:9090`.

Actuator exposes `health`, `info`, `metrics`, `prometheus`, and `caches`. Health details are shown only to authorized users.

## Testing

### Maven tests

Run the test suite:

```powershell
./mvnw test
```

The current test class verifies Spring context startup and the `404` problem response for an unmapped root request.

### k6 load test

The repository includes `k6/shortener.js`. It first verifies `/actuator/health`, then for each iteration:

1. Creates a URL.
2. Retrieves its statistics.
3. Follows the redirect with redirects disabled.
4. Verifies the click count increased.

Start dependencies and the backend:

```powershell
docker compose up --build -d backend mongodb redis
k6 run ./k6/shortener.js
```

Defaults:

| Setting | Default |
| --- | --- |
| `BASE_URL` | `http://localhost:8085` |
| `VUS` | `1000` |
| `RAMP_UP` | `30s` |
| `DURATION` | `2m` |
| `RAMP_DOWN` | `30s` |

PowerShell override examples:

```powershell
$env:BASE_URL = "http://localhost:8085"
$env:VUS = "10"
$env:RAMP_UP = "10s"
$env:DURATION = "5m"
$env:RAMP_DOWN = "10s"
k6 run ./k6/shortener.js
```

The script thresholds require:

- Checks to pass at least 99%.
- HTTP failures below 1%.
- `p95` below 1000 ms for create, stats, and redirect operations.

The default 1000-VU workload can exceed the default per-IP rate limit because k6 requests share the same visible client IP. Raise the rate-limit capacity/refill settings or use a smaller workload when testing full application behavior.

### GitHub Actions

The workflow in `.github/workflows/k6-performance.yaml` runs on pushes and pull requests to `main` or `master`. It builds the JAR with Java 25, starts the Docker stack, waits for health, runs k6, and tears down the stack with volumes removed.

## Troubleshooting

- If MongoDB or Redis is unavailable, verify containers with `docker compose ps`.
- If the backend cannot resolve the infrastructure container names, start it with Compose rather than locally.
- If Docker Compose reports a missing frontend build context, provide the sibling `shortenerClient` repository or start only backend infrastructure and monitoring services.
- If k6 receives `429 Too Many Requests`, the per-IP limit is being reached.
- If `shortUrl` contains the wrong host, set `APP_BASE_URL` or `app.base-url`.
