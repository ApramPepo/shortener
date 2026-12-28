# Agent Guide

This file tells coding agents how to work safely and accurately in this repository.

## Project summary

This is a Java URL-shortener backend organized around domain-oriented, hexagonal-style packages. It uses:

- Java 25 source compatibility.
- Spring Boot 4.1.1.
- Spring MVC and Spring Data.
- MongoDB for persisted short URLs.
- Redis for cache-aside lookups and distributed Bucket4j rate limiting.
- SpringDoc OpenAPI, Actuator, Prometheus, Grafana, Docker Compose, and k6.

Do not assume that an Angular frontend implementation exists in this repository. Docker Compose references an external sibling repository.

## Repository layout

- `src/main/java/com/shortener/presentation`: REST controller, CORS, and exception handling.
- `src/main/java/com/shortener/application`: use cases, DTOs, and outbound application ports.
- `src/main/java/com/shortener/domain`: domain models, repository contract, and generator contract.
- `src/main/java/com/shortener/infrastructure`: MongoDB/Redis adapters, filters, and configuration implementations.
- `src/main/resources/application.properties`: runtime defaults.
- `src/test/java`: existing Spring test coverage.
- `k6/shortener.js`: k6 lifecycle and threshold test.
- `docker-compose.yaml`: MongoDB, Redis, backend, Prometheus, Grafana, and external frontend services.
- `.github/workflows/k6-performance.yaml`: CI performance environment.
- `docs/`: project documentation, including ADRs.

## Runtime rules

### Domain

Keep HTTP and persistence concerns out of `domain`.

- `ShortUrl` is the aggregate/domain entity.
- `ShortCode` is a 4-12 character alphanumeric value object.
- `OriginalUrl` accepts only HTTP or HTTPS URIs.
- `ShortUrlRepository` and `ShortCodeGenerator` are domain contracts.

### Application

`UrlShortenerApplicationService` coordinates use cases:

- Create: validate, generate a code, retry after collisions, persist, then cache.
- Resolve: validate the code, use Redis first, fall back to MongoDB, populate cache, and increment the click count.
- Stats: read MongoDB.
- Delete: evict Redis, then delete MongoDB and return a not-found result if absent.

Preserve cache-aside behavior. Redis is not the source of truth.

### Presentation

REST endpoints are:

- `POST /api/v1/urls`
- `GET /api/v1/urls/{code}`
- `DELETE /api/v1/urls/{code}`
- `GET /{code}`

Use the existing `ProblemDetail` exception handler for HTTP error bodies. Keep redirect behavior on the public `/{code}` endpoint.

### Infrastructure

- MongoDB documents use an indexed unique `shortCode`.
- Click increments are implemented in MongoDB with an atomic `$inc` update.
- Redis keys use the `shorturl:` prefix and the configured TTL.
- Bucket4j keys buckets by client IP, including `X-Forwarded-For` when present.
- Actuator and documentation paths bypass rate limiting.

## Configuration

Read defaults in `application.properties` before changing configuration.

Important values:

- `server.port=8085`
- `app.base-url=http://localhost:8085`
- `app.short-code-length=7`
- `app.cache.ttl=24h`
- `rate-limit.capacity=100`
- `rate-limit.refill-tokens=100`
- `rate-limit.refill-duration=1m`

The Docker Compose backend overrides MongoDB and Redis container hosts and sets `APP_BASE_URL`.

## Change guidelines

- Make surgical changes. Preserve package boundaries and existing naming.
- Add tests for behavior changes.
- Do not introduce a database migration or framework replacement without documenting the decision in `docs/adr/`.
- Do not expose secrets or add credentials to source or Compose.
- Do not claim frontend behavior unless that behavior is also present in the external repository.
- Update directly related documentation and k6 checks when API behavior changes.
- Review generated documentation against actual code and configuration before completing work.

## Validation

Preferred checks:

```powershell
./mvnw test
docker compose config
docker compose up --build -d backend mongodb redis
k6 run ./k6/shortener.js
docker compose down -v
```

For documentation-only changes, verify:

- Every endpoint exists in `UrlRestController`.
- Every property exists in code or Compose overrides.
- Every URL and port is present in the application or Compose configuration.
- k6 defaults and thresholds match `k6/shortener.js`.
- Docker image tags and versions match Maven, Dockerfile, Compose, Prometheus, and Grafana files.

## Documentation

Place project documentation other than the root `README.md` and `AGENTS.md` under `docs/`. Use `docs/adr/NNNN-title.md` for architecture decisions.
