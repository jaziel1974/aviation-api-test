package com.example.aviation.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings for the cache of Airport lookups (ADR-0002). Invalid settings stop the service at startup rather than at
 * the first lookup.
 *
 * @param foundTtl how long a found Airport is answered from the cache
 * @param notFoundTtl how long a lookup the Airport Provider had no Airport for is answered from the cache
 * @param maximumSize the most lookups the cache holds
 */
@ConfigurationProperties("aviation.cache")
public record AirportCacheProperties(Duration foundTtl, Duration notFoundTtl, long maximumSize) {

    public AirportCacheProperties {
        requirePositive(foundTtl, "aviation.cache.found-ttl");
        requirePositive(notFoundTtl, "aviation.cache.not-found-ttl");
        if (maximumSize < 1) {
            throw new IllegalArgumentException("aviation.cache.maximum-size must be at least 1, was " + maximumSize);
        }
    }

    private static void requirePositive(Duration ttl, String property) {
        if (ttl == null || ttl.isNegative() || ttl.isZero()) {
            throw new IllegalArgumentException(property + " must be a positive duration, was " + ttl);
        }
    }
}
