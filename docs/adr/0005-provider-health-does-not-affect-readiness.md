# Airport Provider health does not affect readiness

The circuit breaker state is reported in `/actuator/health` for visibility, but it is excluded from the liveness and readiness groups. If readiness followed the Airport Provider, an outage would pull every replica out of the load balancer at once, and the service could no longer serve cached or last-known-good data, which is exactly the degraded mode ADR-0004 exists for. Readiness answers "can this instance serve requests?", not "is the provider up?".
