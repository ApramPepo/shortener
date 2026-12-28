# ADR 0001: URL Shortener Architecture

- **Status:** Accepted
- **Date:** 2026-12-28
- **Scope:** Backend structure and runtime integrations in this repository

## Context

The project needs a maintainable HTTP URL-shortening service with:

- Persistent short URL records.
- Fast cache-assisted resolution.
- HTTP redirects with click statistics.
- Per-client request limiting.
- API documentation and operational metrics.
- Reproducible local and CI environments.

The repository is a monolithic Spring Boot backend. MongoDB is the persistent store, Redis provides caching and distributed rate-limiter state, and Docker Compose provides the local integration environment.

## Decision

Use a domain-oriented, hexagonal-style architecture implemented with Spring packages.

```text
presentation/rest
        |
        v
application/service
        |
        +--> domain models
        +--> domain repository port
        +--> cache port
        |
        v
infrastructure adapters
        |
        +--> MongoDB
        +--> Redis
```

### Runtime stack

- Java 25 source level.
- Spring Boot 4.1.1.
- Spring MVC for REST endpoints.
- Spring Data MongoDB for persistence.
- Spring Data Redis for cache operations.
- Bucket4j Redis proxy for rate limiting.
- SpringDoc OpenAPI for Swagger and OpenAPI output.
- Micrometer Prometheus export and Spring Actuator for observability.
- Maven Wrapper for builds.
- Docker Compose for MongoDB, Redis, backend, Prometheus, Grafana, and an externally supplied frontend.

### Domain and application layers

`ShortUrl` is the core entity. `ShortCode` and `OriginalUrl` are value objects that enforce valid formats.

The domain repository and short-code generator are interfaces. The application service depends on those contracts and on the `CachePort` cache contract instead of depending directly on MongoDB or Redis.

This keeps use-case logic independent of HTTP and persistence details and allows infrastructure implementations to be replaced.

### Persistence

MongoDB stores `ShortUrlDocument` records in the `short_urls` collection.

The record contains:

- MongoDB document ID.
- Unique short code.
- Original URL.
- Creation timestamp.
- Click count.

Spring Data MongoDB creates the unique short-code index when auto-index creation is enabled. The repository adapter maps MongoDB documents to and from domain entities.

MongoDB remains the system of record. It also stores click counts, and the redirect path atomically increments `clickCount` using MongoDB's `$inc` update.

### Cache

Redis acts as a cache-aside lookup for short code to original URL mappings.

Create stores a mapping after successful persistence. Resolve looks for the mapping first and falls back to MongoDB on a miss. A MongoDB lookup repopulates Redis. Delete evicts the Redis entry before deleting the MongoDB record.

Cache entries expire after `app.cache.ttl`, which defaults to 24 hours.

This cache contains no authoritative record. If Redis is unavailable or a key expires, MongoDB lookup remains the source of truth.

### Short-code generation

The configured length defaults to seven characters. Generation uses Java `SecureRandom` and an alphanumeric alphabet containing digits and ASCII letters.

Before persistence, the application checks whether the generated code already exists and retries up to ten times. The MongoDB unique index is also enforced as a persistence constraint.

### Rate limiting

Bucket4j 8.10.1 uses Redis as a distributed proxy backend.

Buckets are keyed by client IP. The filter checks `X-Forwarded-For` and uses the first address when present; otherwise it uses the servlet remote address.

The default bucket capacity and refill tokens are both 100, with a one-minute refill duration. `/actuator`, `/swagger`, `/api-docs`, and `/v3/api-docs` bypass the filter.

### HTTP API

The REST controller exposes:

| Method | Path | Behavior |
| --- | --- | --- |
| `POST` | `/api/v1/urls` | Creates a short URL |
| `GET` | `/api/v1/urls/{code}` | Returns URL metadata and statistics |
| `DELETE` | `/api/v1/urls/{code}` | Deletes a short URL |
| `GET` | `/{code}` | Redirects to the original URL with HTTP 302 |

Input requires a nonblank HTTP or HTTPS URL no longer than 2048 characters.

Domain and validation exceptions use Spring `ProblemDetail` responses through `@RestControllerAdvice`. Missing URLs return 404, invalid input returns 400, duplicate-code handling is 409, and unexpected failures return 500. The rate-limit filter separately returns 429 JSON.

CORS allows `http://localhost:4200` and permits GET, POST, PUT, DELETE, and OPTIONS. Credentials are allowed.

### Observability

Spring Actuator exposes health, info, metrics, Prometheus, and cache endpoints. Health details require authorization.

Prometheus is configured to scrape `backend:8085/actuator/prometheus` every 15 seconds. Grafana is provisioned to use Prometheus as its default datasource.

### Deployment

Docker Compose declares:

- MongoDB 7.
- Redis 7 Alpine.
- The backend built from the repository Dockerfile.
- Prometheus 2.54.0.
- Grafana 11.2.0.
- An external frontend built from `../shortenerClient`.

The backend container uses MongoDB and Redis service names for infrastructure access and exposes port 8085. Compose waits for MongoDB and Redis health checks before starting the backend.

The frontend is a runtime Compose dependency only. Its source and implementation are outside this repository.

## Request flows

### Create

1. Validate `originalUrl`.
2. Validate it as an HTTP or HTTPS URI.
3. Generate a short code.
4. Check MongoDB for collisions.
5. Persist the short URL with zero clicks.
6. Store the original URL in Redis.
7. Return the short URL, creation timestamp, and click count.

### Resolve and redirect

1. Validate the short-code format.
2. Check Redis.
3. If missing, read MongoDB and populate Redis.
4. Increment the MongoDB click count.
5. Return the original URL as the redirect `Location`.

### Stats

Read the MongoDB record and return the short code, short URL, original URL, creation timestamp, and click count.

### Delete

Evict Redis first. Delete the MongoDB record. Return 404 if no record was deleted.

## Consequences

### Benefits

- Clear separation between use cases and infrastructure.
- MongoDB provides durable storage.
- Redis reduces repeated MongoDB reads for known short URLs.
- Redis-backed rate limiting can span application instances.
- Atomic MongoDB increments avoid a read-modify-write click-counter race.
- Docker Compose gives a reproducible local integration topology.
- Actuator and Prometheus expose operational metrics.
- k6 exercises the main API lifecycle with measurable thresholds.

### Costs and limitations

- The application is monolithic; its components do not have separate deployment boundaries.
- Redis cache and MongoDB write order is not a distributed transaction.
- `X-Forwarded-For` trust is not restricted to known proxies, so a public deployment may need proxy validation.
- Click count is not counted through cache-only reads; the application increments MongoDB for every cache hit or miss before redirecting.
- Short-code uniqueness depends on random collision checks plus a unique MongoDB index.
- The Dockerfile build stage adds Maven inside a JDK 25 Alpine image, while `../../pom.xml` declares Java 25 source compatibility.
- The Compose frontend build depends on a repository outside this project.
- The current tests are primarily context and unmapped-resource tests; they do not cover the full API lifecycle.
- k6's default 1000-VU workload can trigger the default per-IP limit, so it is not an unconstrained capacity test unless the limit is raised.

## Alternatives rejected or not implemented

- **Redis as the source of truth:** rejected because MongoDB is the persistent system of record and Redis is used as a cache-aside component.
- **Custom database implementation:** not adopted; Spring Data MongoDB supplies the repository implementation.
- **In-process rate limiting:** not adopted; the application uses Redis-backed Bucket4j state.
- **Frontend implementation in this repository:** not present. Compose expects an external sibling repository.
- **Authentication and authorization:** not implemented. The API is currently open apart from health-detail authorization configuration.
- **Custom short-code service or collision generation protocol:** not implemented beyond the random generator and retry loop in the application service.

## Testing and validation

The Maven test suite starts the Spring context and verifies a root unmapped-resource response.

The k6 script starts with an Actuator health check and then creates, reads, redirects, and re-reads a short URL. It disables redirects to avoid contacting external destinations and requires:

- 99% or better check pass rate.
- HTTP failure rate below 1%.
- 1000 ms or lower p95 create, stats, and redirect duration.

The GitHub Actions workflow builds the backend, starts the Compose stack, waits for backend health, executes k6, and removes volumes during teardown.

## Review checklist

- [x] Every package and runtime dependency matches repository source.
- [x] Every endpoint matches `UrlRestController`.
- [x] MongoDB is documented as the source of truth.
- [x] Redis is documented as cache and rate-limit state, not persistence.
- [x] Prometheus and Grafana behavior matches repository configuration.
- [x] k6 defaults and thresholds match `../../k6/shortener.js`.
- [x] Docker Compose services match `../../docker-compose.yaml`.
- [x] No frontend internals are inferred from the external Compose build context.
