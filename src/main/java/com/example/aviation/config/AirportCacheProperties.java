package com.example.aviation.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings for the cache of Airport lookups (ADR-0002).
 *
 * @param foundTtl how long a found Airport is answered from the cache
 * @param notFoundTtl how long a lookup the Airport Provider had no Airport for is answered from the cache
 * @param maximumSize the most lookups the cache holds
 */
@ConfigurationProperties("aviation.cache")
public record AirportCacheProperties(Duration foundTtl, Duration notFoundTtl, long maximumSize) {
}
