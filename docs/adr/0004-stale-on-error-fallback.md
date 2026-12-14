# Serve last known good data when the provider fails

When the provider is unavailable (circuit open, retries exhausted) we answer from a separate last-known-good store kept for 24 h, flagged with an `X-Data-Stale: true` header, and only return 503 with `Retry-After` when nothing is stored. Airport data is near-static, so day-old data is far more useful to callers than an error; the flag keeps the degradation transparent.
