# Local in-memory cache (Caffeine) instead of a distributed cache

Airport data changes rarely and the provider itself declares it fresh for one hour (`cache-control: max-age=3600`). We cache per instance with Caffeine (1 h TTL, bounded size, short TTL for not-found) rather than Redis: it adds no infrastructure, keeps every instance interchangeable (the cache is a disposable optimisation, not state), and the cost of N replicas each warming their own cache is negligible. Redis becomes worthwhile if the replica count grows enough that combined cache misses approach the provider's rate limit.
