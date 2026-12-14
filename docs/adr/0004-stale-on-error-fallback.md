# Serve last known good data when the provider fails

When the Airport Provider fails for any reason (circuit open, limiter refusal, 429, timeouts or 5xx after retries, an invalid payload) we answer from a separate last-known-good store kept for 24 h, flagged with an `X-Data-Stale: true` header, and only return the 502, 503 (with `Retry-After`) or 504 for that failure when nothing is stored. A not-found result is not a failure and never falls back. Airport data is near-static, so day-old data is far more useful to callers than an error; the flag keeps the degradation transparent.
