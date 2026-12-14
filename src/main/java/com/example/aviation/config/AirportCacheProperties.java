package com.example.aviation.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings for the cache of Airport lookups (ADR-0002) and for the last-known-good store (ADR-0004). Invalid settings
 * stop the service at startup rather than at the first lookup.
 *
 * @param foundTtl how long a found Airport is answered from the cache
 * @param notFoundTtl how long a lookup the Airport Provider had no Airport for is answered from the cache
 * @param maximumSize the most lookups the cache holds
 * @param lastKnownGoodTtl how long a found Airport can still be answered, flagged stale, when the Airport Provider
 *     fails
 * @param lastKnownGoodMaximumSize the most Airports the last-known-good store holds
 */
@ConfigurationProperties("aviation.cache")
public record AirportCacheProperties(
        Duration foundTtl,
        Duration notFoundTtl,
        long maximumSize,
        Duration lastKnownGoodTtl,
        long lastKnownGoodMaximumSize) {

    public AirportCacheProperties {
        requirePositive(foundTtl, "aviation.cache.found-ttl");
        requirePositive(notFoundTtl, "aviation.cache.not-found-ttl");
        requireAtLeastOne(maximumSize, "aviation.cache.maximum-size");
        requirePositive(lastKnownGoodTtl, "aviation.cache.last-known-good-ttl");
        requireAtLeastOne(lastKnownGoodMaximumSize, "aviation.cache.last-known-good-maximum-size");
    }

    private static void requirePositive(Duration ttl, String property) {
        if (ttl == null || ttl.isNegative() || ttl.isZero()) {
            throw new IllegalArgumentException(property + " must be a positive duration, was " + ttl);
        }
    }

    private static void requireAtLeastOne(long size, String property) {
        if (size < 1) {
            throw new IllegalArgumentException(property + " must be at least 1, was " + size);
        }
    }
}
