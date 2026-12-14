# Blocking RestClient on virtual threads instead of WebFlux

The service is one I/O-bound endpoint that waits on a slow, unreliable provider. We use Spring's synchronous `RestClient` with Java 21 virtual threads (`spring.threads.virtual.enabled=true`) instead of reactive WebFlux: virtual threads give the same scalability for blocking I/O while keeping code, stack traces, MDC-based correlation IDs and Resilience4j integration simple and conventional.
