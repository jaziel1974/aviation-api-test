# Handoff: Aviation API Wrapper — next step: write the spec

## Goal of the next session

Turn the agreed design into a **spec** (via `mattpocock-skills:to-spec`). The design is fully settled through a `grill-with-docs` session; the user confirmed every decision. Do **not** re-open decisions; the spec should formalise them. No code has been written yet.

The user writes in **Portuguese**; all project artifacts (README, spec, ADRs, glossary, code) are in **English**.

## Source material (read these, don't re-derive)

- Assignment PDF: not in the repo (the user has it). It asks for a Java + Spring Boot microservice that looks up airports by ICAO code via https://aviationweather.gov/data/api/, graded on scalability, resilience, extensibility, observability and security. The time budget is about 90 min. Deliverables: a public GitHub repo, a README (run, tests, assumptions, architecture decisions, error handling, AI usage) and at least one integration test.
- Repo: https://github.com/jaziel1974/aviation-api-test (this repo)
  - `GLOSSARY.md`: domain language (ICAO Code, IATA Code, Airport, Location, Runway, Designator, Airport Provider). Use these terms; say "Airport Provider", not "upstream".
  - `docs/adr/0001`–`0006`: the provider port, Caffeine instead of Redis, RestClient with virtual threads, stale-on-error fallback, readiness ignoring provider health, and proactive + reactive rate limiting (503 instead of 429).

## Verified facts about the Airport Provider

- Endpoint: `GET https://aviationweather.gov/api/data/airport?ids=KJFK&format=json`. It returns a **JSON array**.
- Fields: `icaoId`, `iataId`, `name` (trailing space), `state`, `country`, `lat`, `lon`, `elev` (**metres**; KJFK = 4), and `runways[]` with `id` (e.g. `04L/22R`), `dimension` (`"12079x200"`, feet), `surface` (`C`, `A`, …) and `alignment`. It also has cryptic codes (`owner`, `tower`, `beacon`, `freqs`…) that we drop.
- An unknown ICAO returns **HTTP 204, empty body**.
- `cache-control: max-age=3600`.
- Published quota: **100 requests/minute**.
- Environment: Java 21.0.13, Maven 3.9.11 and Docker 29.9 are available here.

## Decisions not captured in ADRs (the spec must include them)

- **Stack and packaging:**
  - Java 21, latest stable Spring Boot 3.x, Maven wrapper, package `com.example.aviation`.
  - Packages: `api/`, `domain/` (Airport, IcaoCode, Runway, AirportProvider port, AirportService), `provider/aviationweather/` (adapter, DTOs, mapper) and `config/`. The domain does not depend on web or provider code.
- **Endpoint:** `GET /api/v1/airports/{icaoCode}`. ICAO lookup only.
- **Validation:** `^[A-Za-z0-9]{4}$`, normalised to upper case. Invalid input gets 400 without calling the provider.
- **Response shape:** `icaoCode`, `iataCode` (nullable), `name` (trimmed, original case), `location{latitude, longitude, elevationMeters, country, region}` and `runways[{designator, lengthFeet, widthFeet, surface}]`.
- **Lenient mapping:**
  - an unknown surface becomes `UNKNOWN` plus a WARN log;
  - an unparseable dimension becomes null lengths;
  - with several array items, pick the one whose `icaoId` matches;
  - only a missing `icaoId` or `name` gives 502.
- **Errors (RFC 9457 Problem Details):**

  | Situation | Response |
  |---|---|
  | Invalid ICAO | 400 |
  | Not found (provider 204) | 404 |
  | Circuit open or limiter refused, no stale data | 503 + `Retry-After` |
  | Provider 429, no stale data | 503, passing on the provider's `Retry-After` if present |
  | Timeout after retries | 504 |
  | Provider 5xx after retries, or unreadable payload | 502 |

  No stack traces or provider details leak to the caller.
- **Resilience (Resilience4j):**
  - connect timeout 2 s and read timeout 3 s;
  - Retry: 3 attempts, exponential backoff with jitter, only on timeout and 5xx, never on 4xx, 204 or 429;
  - CircuitBreaker around the call;
  - RateLimiter at 90/min per instance with 0 s wait.
- **Caching:** Caffeine with a 1 h TTL and bounded size; not-found results are cached for 5 min. The last-known-good store keeps entries for 24 h and is used only on provider failure, with the response flagged by `X-Data-Stale: true`.
- **Observability:**
  - Actuator exposes `health`, `info` and `prometheus` only.
  - Micrometer + Prometheus, which includes the Resilience4j metrics.
  - JSON structured logs, with an `X-Request-Id` correlation ID in the MDC that is echoed on the response.
  - The circuit breaker shows in health but is excluded from the liveness and readiness groups.
- **Security:**
  - No auth (the assignment says no user management).
  - Validated input and non-root container.
  - Per-client rate limiting is documented as the API gateway's job.
- **Config:** everything tunable is in `application.yml` and can be overridden by env vars: provider base URL, timeouts, resilience parameters and TTLs. A `test` profile points at WireMock.
- **API docs:** springdoc-openapi, with Swagger UI at `/swagger-ui.html` and success and error examples. The README has a curl example.
- **Tests:**
  - Integration tests use WireMock and `@SpringBootTest`, covering success, 204→404, 5xx then retry then success, timeout and an open circuit.
  - Unit tests cover the mapper and `IcaoCode`.
  - No tests call the real API.
- **Delivery:**
  - Multi-stage Dockerfile and `docker-compose.yml`.
  - README in English with an "Architecture Decisions" section: one brief line of rationale per decision (the user asked for this explicitly), linking the ADRs.
- **Workflow after the spec:** TDD in vertical slices with one descriptive commit per slice:
  1. Happy path end to end (WireMock).
  2. Validation, 400 and 404.
  3. Cache.
  4. Retry, timeout and circuit breaker.
  5. Stale-on-error fallback.
  6. Observability and OpenAPI.
  7. Docker and README.

## Open items

- **GitHub repo:** https://github.com/jaziel1974/aviation-api-test (public).

## Suggested skills

- `mattpocock-skills:to-spec`: **main task**. Write the spec from this handoff, the glossary and the ADRs.
- `mattpocock-skills:domain-modeling`: keep `GLOSSARY.md` and the ADRs in sync if the spec surfaces new terms or decisions.
- `mattpocock-skills:codebase-design`: deep-module vocabulary for describing the `AirportProvider` seam and the service interface in the spec.
- Afterwards: `mattpocock-skills:to-tickets` (split the spec into slices), `mattpocock-skills:tdd` (implementation), `mattpocock-skills:code-review` and `mattpocock-skills:pr`.

If those skills are missing in a fresh container, reinstall them with:
`claude plugin marketplace add anthropics/claude-plugins-official && claude plugin install mattpocock-skills@claude-plugins-official`
