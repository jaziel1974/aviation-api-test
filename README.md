# Aviation API Wrapper

A small Java 21 / Spring Boot service that answers "what is this Airport?" for one ICAO Code. It gets the data from an
Airport Provider (today aviationweather.gov) and returns a clean, stable JSON description: name, IATA Code, Location
and Runways.

- **One endpoint:** `GET /api/v1/airports/{icaoCode}`. The ICAO Code is case-insensitive.
- **Errors:** every error the service handles is RFC 9457 Problem Details (`application/problem+json`).
- **Resilience:** a cache, a retry, a circuit breaker and a rate limiter protect the Airport Provider. When it fails,
  the service answers with last-known-good data, flagged `X-Data-Stale: true`.
- **Operations:** health probes, Prometheus metrics, JSON logs with a request ID, and a Swagger UI.

The terms (Airport, ICAO Code, Runway, Designator, Airport Provider, last-known-good store, stale) are defined in
[GLOSSARY.md](GLOSSARY.md).

## Run

### With Docker

Needs Docker with Compose v2. No Java is needed.

```sh
docker compose up --build
```

The service listens on port 8080. The container turns `healthy` when `/actuator/health/liveness` answers
(`docker compose ps`).

### Locally

Needs a JDK 21. The Maven wrapper downloads Maven on the first run.

```sh
./mvnw spring-boot:run          # Linux, macOS, Git Bash
mvnw.cmd spring-boot:run        # Windows cmd or PowerShell
```

### Try it

```sh
curl -i -H 'X-Request-Id: my-trace-1' http://localhost:8080/api/v1/airports/KJFK
```

The response echoes `X-Request-Id`. Without the header, it carries a generated UUID. An example of what a real call
returns (the Airport Provider's data can change):

```http
HTTP/1.1 200
X-Request-Id: my-trace-1
Content-Type: application/json

{
  "icaoCode": "KJFK",
  "iataCode": "JFK",
  "name": "NEW YORK/JOHN F KENNEDY INTL",
  "location": {
    "latitude": 40.6399,
    "longitude": -73.7787,
    "elevationMeters": 4,
    "country": "US",
    "region": "NY"
  },
  "runways": [
    { "designator": "04L/22R", "lengthFeet": 12079, "widthFeet": 200, "surface": "CONCRETE" },
    { "designator": "04R/22L", "lengthFeet": 8400, "widthFeet": 200, "surface": "ASPHALT" },
    { "designator": "13L/31R", "lengthFeet": 10000, "widthFeet": 200, "surface": "CONCRETE" },
    { "designator": "13R/31L", "lengthFeet": 14511, "widthFeet": 200, "surface": "CONCRETE" }
  ]
}
```

- `iataCode` and `location.region` can be `null`. `lengthFeet` and `widthFeet` are `null` when the Airport Provider's
  dimensions can't be read.
- `surface` is `CONCRETE`, `ASPHALT` or `UNKNOWN`.

The Swagger UI is at <http://localhost:8080/swagger-ui.html>, with success and error examples. The OpenAPI description
is at <http://localhost:8080/v3/api-docs>.

### Configuration

Every tunable is in [application.yml](src/main/resources/application.yml), next to the environment variable that
overrides it. All of them are optional. [docker-compose.yml](docker-compose.yml) shows some of them, set to their
defaults.

| Environment variable | Default | What it sets |
|---|---|---|
| `AVIATION_PROVIDER_AVIATIONWEATHER_BASEURL` | `https://aviationweather.gov` | The Airport Provider's base URL |
| `AVIATION_PROVIDER_AVIATIONWEATHER_CONNECTTIMEOUT` | `2s` | Connect timeout, per attempt |
| `AVIATION_PROVIDER_AVIATIONWEATHER_READTIMEOUT` | `3s` | Read timeout, per attempt |
| `AVIATION_CACHE_FOUNDTTL` | `1h` | How long a found Airport stays in the cache |
| `AVIATION_CACHE_NOTFOUNDTTL` | `5m` | How long a not-found result stays in the cache |
| `AVIATION_CACHE_MAXIMUMSIZE` | `10000` | Maximum entries in the cache |
| `AVIATION_CACHE_LASTKNOWNGOODTTL` | `24h` | How long an Airport stays in the last-known-good store |
| `AVIATION_CACHE_LASTKNOWNGOODMAXIMUMSIZE` | `10000` | Maximum entries in the last-known-good store |
| `RESILIENCE4J_RATELIMITER_INSTANCES_AVIATIONWEATHER_LIMITFORPERIOD` | `90` | Airport Provider calls per minute, per instance |
| `RESILIENCE4J_RETRY_INSTANCES_AVIATIONWEATHER_MAXATTEMPTS` | `3` | Attempts per lookup, the first one included |
| `RESILIENCE4J_CIRCUITBREAKER_INSTANCES_AVIATIONWEATHER_WAITDURATIONINOPENSTATE` | `30s` | How long the circuit stays open |
| `LOGGING_STRUCTURED_FORMAT_CONSOLE` | `ecs` | Log format: `ecs`, `logstash`, `gelf`, or empty for plain text |
| `JAVA_TOOL_OPTIONS` (Docker only) | `-XX:MaxRAMPercentage=75` | JVM options |

The other Resilience4j settings (backoff, sliding window, failure rate) follow the same pattern: the instance name
`aviationweather` is lower case without separators, so Spring's relaxed binding maps them.

## Tests

```sh
./mvnw verify
```

The tests never call the real aviationweather.gov. A WireMock server stands in for the Airport Provider and replays
the real payload shape (an array, a name with a trailing space, `elev` in metres, `dimension` like `"12079x200"`). No
Docker is needed.

The tests check only what is visible from outside: the HTTP status, the headers, the body and how many calls the
Airport Provider received. There are three seams:

- **The HTTP API, the main seam** (`@SpringBootTest` on a random port, with WireMock):
  - `AirportLookupApiTest`: the lookup, validation, 404, the cache, retry, timeouts, the circuit breaker, an Airport
    Provider 429, the stale fallback and Problem Details;
  - `AirportLookupRateLimitTest`: the proactive rate limit, in its own Spring context;
  - `ObservabilityApiTest`: the actuator surface, the probes, the metrics, `X-Request-Id` and the OpenAPI description.
- **The aviationweather.gov mapper**, unit tests: `AviationWeatherAirportMapperTest`.
- **`IcaoCode`** validation and normalisation, unit tests: `IcaoCodeTest`.

Each HTTP test starts cold: the caches are empty, the circuits are closed and WireMock is reset, so the order the tests
run in doesn't matter.

## Assumptions

- **No matching `icaoId` is not found.** When the Airport Provider returns a non-empty array but no item has the
  requested ICAO Code, the answer is 404, not 502. The exception: when an item has no `icaoId` at all, it might be the
  requested Airport, so the payload can't be used and the answer is 502.
- **Not found does not clear the last-known-good store.** A not-found result from the Airport Provider does not remove
  an Airport already in the last-known-good store. If an Airport is withdrawn, it can still be served stale for up to
  24 h by default, but only while the Airport Provider is failing.
- **The rate limit is per instance.** By default, the limiter allows 90 calls per minute in each instance. With N
  replicas, set `RESILIENCE4J_RATELIMITER_INSTANCES_AVIATIONWEATHER_LIMITFORPERIOD` to 90 / N, or move the limiter to a
  shared store ([ADR-0006](docs/adr/0006-proactive-and-reactive-provider-rate-limiting.md)). The cache (1 h by default)
  keeps the real traffic far below the quota in normal operation.
- **The cache is per instance.** Each replica warms its own cache
  ([ADR-0002](docs/adr/0002-local-cache-not-redis.md)).
- **One known log limit.** A log line that Tomcat writes after an exception escapes Spring MVC has no `requestId`.
  Every error raised inside Spring MVC has one.
- **Airport data is near-static.** The Airport Provider itself declares it fresh for an hour
  (`cache-control: max-age=3600`), so data up to 24 h old is more useful than an error.
- **Units.** The Airport Provider gives the elevation in metres and the Runway dimensions in feet. The field names say
  so (`elevationMeters`, `lengthFeet`, `widthFeet`).

## Architecture Decisions

Four packages, with the domain at the centre. `domain` depends on neither the web nor the Airport Provider:

```text
api ───────────────────────► domain ◄──────────── provider.aviationweather
(controller, Problem         (IcaoCode, Airport,  (RestClient, DTOs, mapper,
 Details, X-Request-Id)       AirportService,      retry, circuit breaker,
                              AirportProvider)     rate limiter)
                               ▲                             ▲
config ────────────────────────┴─────────────────────────────┘
(typed properties, caches, RestClient, OpenAPI: wires the other packages together)
```

`AirportService` hides the cache and the fallback behind one operation: a cache hit answers fresh; a miss calls the
`AirportProvider` port and writes a found Airport to the cache and the last-known-good store; a failure answers from
the last-known-good store, flagged stale.

| ADR | Decision | Why |
|---|---|---|
| [0001](docs/adr/0001-airport-provider-port.md) | Airport data is reached through an `AirportProvider` port | aviationweather.gov may be unstable or replaced: a new Airport Provider is one new adapter, with no change to the API or the domain. |
| [0002](docs/adr/0002-local-cache-not-redis.md) | A local Caffeine cache, not Redis | Airport data rarely changes; a per-instance cache adds no infrastructure and keeps every replica interchangeable. |
| [0003](docs/adr/0003-restclient-with-virtual-threads.md) | A blocking `RestClient` on virtual threads, not WebFlux | The same scalability for blocking I/O, with simpler code, stack traces, MDC request IDs and Resilience4j integration. |
| [0004](docs/adr/0004-stale-on-error-fallback.md) | Serve last-known-good data when the Airport Provider fails | Day-old Airport data is more useful than an error; `X-Data-Stale: true` tells the caller the answer is stale. |
| [0005](docs/adr/0005-provider-health-does-not-affect-readiness.md) | Airport Provider health does not affect readiness | An outage must not pull every replica out of the load balancer while they can still serve cached and stale data. |
| [0006](docs/adr/0006-proactive-and-reactive-provider-rate-limiting.md) | Proactive and reactive rate limiting, surfaced as 503 | Stay under the Airport Provider's 100 requests per minute; 429 would wrongly tell the caller that *they* exceeded *their* quota. |

## Error Handling

Every error raised inside Spring MVC is RFC 9457 Problem Details (`application/problem+json`) with `type`, `title`,
`status`, `detail` and `instance`. The `detail` is written for the consumer: it never contains Airport Provider URLs
or bodies, exception messages or stack traces. Two kinds of error never reach Spring MVC: a request that Tomcat
rejects first (such as a malformed URL encoding, `/api/v1/airports/%ZZ`) gets Tomcat's short HTML 400 page, and an
error raised in a servlet filter gets Spring Boot's JSON error. Neither shows internals.

When the Airport Provider fails, any Airport looked up successfully in the last 24 h (by default) is answered 200 with
`X-Data-Stale: true`. The 502, 503 and 504 below apply only when nothing is stored
([ADR-0004](docs/adr/0004-stale-on-error-fallback.md)).

| Situation | Status | Notes |
|---|---|---|
| The ICAO Code is not exactly four letters or digits | 400 | The Airport Provider is not called. |
| The Airport Provider has no such Airport (204, an empty array, or no matching `icaoId`) | 404 | Cached for 5 min by default. |
| The circuit is open or the rate limiter refused, nothing stale | 503 | `Retry-After` in seconds: the circuit's remaining open-state wait, or the rest of the limiter's period. |
| The Airport Provider answered 429, nothing stale | 503 | Passes on the Airport Provider's `Retry-After` when present. Not 429: the quota is not the caller's. |
| Timeouts after all retries, nothing stale | 504 | |
| 5xx after all retries, or a payload that can't be used, nothing stale | 502 | |
| Any unexpected error | 500 | Logged in full; the response says nothing about it. |

Framework errors (an unknown path, a wrong method) are Problem Details too. An example 400:

```json
{
  "type": "about:blank",
  "title": "Bad Request",
  "status": 400,
  "detail": "The ICAO Code must be exactly four letters or digits.",
  "instance": "/api/v1/airports/KJ"
}
```

The Swagger UI shows an example of each error from 400 to 504.

## Observability

### Endpoints

| Endpoint | What it shows |
|---|---|
| `/actuator/health` | Overall health, with the circuit breaker's state. DOWN (503) while the circuit is open. |
| `/actuator/health/liveness` | Liveness. Ignores the Airport Provider. The container healthcheck probes this. |
| `/actuator/health/readiness` | Readiness. Ignores the Airport Provider ([ADR-0005](docs/adr/0005-provider-health-does-not-affect-readiness.md)). |
| `/actuator/info` | The build: artifact, version and time. |
| `/actuator/prometheus` | Prometheus metrics. |

Everything else under `/actuator`, including `/actuator` itself, answers 404. Probe liveness and readiness, never
`/actuator/health`: an Airport Provider outage would otherwise mark every instance unhealthy.

### Metrics

The useful series in `/actuator/prometheus`:

- `http_server_requests_seconds_*`: requests by URI, status and outcome;
- `cache_gets_total{cache="airports"|"airports-last-known-good",result="hit"|"miss"}`: the cache and the
  last-known-good store;
- `resilience4j_circuitbreaker_state{name="aviationweather"}`, `resilience4j_retry_calls_total` and
  `resilience4j_ratelimiter_available_permissions`;
- `airports_served_stale_total`: responses served stale. An alert on it catches a long Airport Provider outage.

### Logs

Logs are one ECS JSON line per event. Every line written for a request has a top-level `requestId` field, the same
value as the `X-Request-Id` response header. A well-formed `X-Request-Id` (`[A-Za-z0-9._-]{1,64}`) is reused; anything
else is replaced by a UUID.

`LOGGING_STRUCTURED_FORMAT_CONSOLE` switches the format to `logstash` or `gelf`, or to plain text when empty. For
example, in `docker-compose.yml`: `LOGGING_STRUCTURED_FORMAT_CONSOLE: ""`.

## Security

- **No authentication.** The assignment has no users. Put the service behind an API gateway, which also owns
  **per-client rate limiting**: the service's own limiter protects the Airport Provider, not the service.
- **Input is validated first.** An invalid ICAO Code is rejected before any call to the Airport Provider.
- **No internals in responses.** No stack traces, exception messages or Airport Provider details, also for errors
  raised outside Spring MVC.
- **A minimal actuator.** Only `health`, `info` and `prometheus`. `/actuator/health` shows the circuit breaker's
  details and the disk space, including the path of the working directory; restrict it at the gateway if that matters.
- **Public API docs.** `/v3/api-docs` and the Swagger UI are public, as the spec asks.
- **Request IDs are sanitised.** A consumer's well-formed `X-Request-Id` is written to the logs. A malformed one is
  never echoed or logged, so it can't inject log lines.
- **A non-root container.** The image runs as user `app` (UID 10001) on a JRE-only image.

## Known Limits and Further Work

Accepted for this version:

- **Only `A` and `C` surface codes are mapped** (to `ASPHALT` and `CONCRETE`). Any other code gives `UNKNOWN` and a
  WARN log line, so the mapping can be extended from real traffic.
- **A field of the wrong type fails the payload.** For example, `"elev": "N/A"` gives a 502, not a null elevation.
  A missing optional field, an unknown surface or unreadable dimensions do degrade only that field.
- **An Airport Provider `Retry-After` in HTTP-date form is not passed on.** Only delta-seconds (the usual form) is
  read; otherwise the 503 has no `Retry-After`.

Next steps, if the service grows:

- **Request coalescing.** Concurrent lookups of the same uncached ICAO Code each call the Airport Provider. Loading
  through the cache (one call per key at a time) would remove the duplicates.
- **An overall deadline per request.** The worst case is about 11 s by default (3 attempts × 3 s read timeout, plus
  backoff). A time limit around the whole lookup would cap it below the callers' timeouts.
- **A separate management port.** The actuator shares port 8080 with the API. `MANAGEMENT_SERVER_PORT` moves it to a
  port that only the platform can reach (the Dockerfile's healthcheck URL would then change with it).
- **A shared rate limiter and cache** (Redis) once the replica count makes per-instance limits impractical
  (ADR-0002, ADR-0006).
- **Quota draining.** A client can spend the Airport Provider budget with many valid but unknown ICAO Codes. The API
  gateway's per-client rate limiting is the protection.

## AI Usage

This project was built with Claude Code (Anthropic) as a pair:

- **Design.** The design was settled in a grilling session with Claude, which questioned each choice. The outcome was
  recorded in [GLOSSARY.md](GLOSSARY.md) and ADR-0001…0006.
- **Spec and tickets.** Claude wrote the spec (#1) and split it into tickets #2–#8 from that design.
- **Implementation.** Each ticket was built test-first (red, green, refactor) with Claude Code, in vertical slices. I
  decided the seams, the trade-offs and each outward step (push, PR, merge).
- **Review.** Before each merge, two reviewers ran in parallel (Standards and Spec); I chose which findings to fix.
- **Verification.** Every behaviour is covered by the test suite against WireMock. The Airport Provider facts (204 for
  an unknown ICAO Code, `elev` in metres, dimensions in feet) were checked against the real API by hand.
