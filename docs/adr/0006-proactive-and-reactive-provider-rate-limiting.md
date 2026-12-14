# Proactive and reactive rate limiting towards the Airport Provider, surfaced as 503

aviationweather.gov publishes a quota of 100 requests per minute. We enforce it on both sides:
- **Proactive:** a client-side limiter (Resilience4j, 90 req/min per instance, no waiting) refuses calls before they reach the provider.
- **Reactive:** a provider 429 is never retried within the request; it counts as a circuit breaker failure.

Either way the request falls back to last-known-good data (ADR-0004). With no stored data we return **503 with `Retry-After`**, not 429: 429 would tell our caller that *they* exceeded *their* quota, when it is our dependency that is saturated.

## Considered Options

- **Reactive only** (no local limiter): simpler and independent of replica count, but it only learns about the quota by breaching it, and the provider's documentation explicitly asks clients to stay under it.

## Consequences

The limiter is per instance. With N replicas the limit must be divided by N or moved to a shared store (e.g. a Redis-backed limiter). The one-hour cache keeps real provider traffic far below the quota in normal operation.
