package com.example.aviation.config;

import com.example.aviation.domain.Airport;
import com.example.aviation.domain.AirportProvider;
import com.example.aviation.domain.AirportService;
import com.example.aviation.domain.IcaoCode;
import com.example.aviation.provider.aviationweather.AviationWeatherAirportProvider;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Expiry;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.ratelimiter.RateLimiterRegistry;
import io.github.resilience4j.retry.RetryRegistry;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.cache.CaffeineCacheMetrics;
import java.util.Optional;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.ClientHttpRequestFactorySettings;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
class AirportConfig {

    /** The Resilience4j instance name under {@code resilience4j.*.instances} in application.yml. */
    private static final String AVIATIONWEATHER = "aviationweather";

    @Bean
    AirportProvider airportProvider(
            RestClient.Builder restClientBuilder,
            AviationWeatherProperties properties,
            RetryRegistry retryRegistry,
            CircuitBreakerRegistry circuitBreakerRegistry,
            RateLimiterRegistry rateLimiterRegistry) {
        // The JDK HttpClient, whatever else is on the classpath: Apache HttpClient (brought in by WireMock in tests)
        // would re-send a 429 or 503 on its own, behind the retry policy's back.
        RestClient restClient = restClientBuilder
                .baseUrl(properties.baseUrl())
                .requestFactory(ClientHttpRequestFactoryBuilder.jdk().build(ClientHttpRequestFactorySettings.defaults()
                        .withTimeouts(properties.connectTimeout(), properties.readTimeout())))
                .build();
        return new AviationWeatherAirportProvider(
                restClient,
                retryRegistry.retry(AVIATIONWEATHER),
                circuitBreakerRegistry.circuitBreaker(AVIATIONWEATHER),
                rateLimiterRegistry.rateLimiter(AVIATIONWEATHER));
    }

    /** Found Airports and not-found results share one bounded cache, each kept for its own TTL. */
    @Bean
    Cache<IcaoCode, Optional<Airport>> airportCache(AirportCacheProperties properties, MeterRegistry meterRegistry) {
        Cache<IcaoCode, Optional<Airport>> cache = Caffeine.newBuilder()
                .maximumSize(properties.maximumSize())
                .expireAfter(Expiry.<IcaoCode, Optional<Airport>>writing((icaoCode, result) ->
                        result.isPresent() ? properties.foundTtl() : properties.notFoundTtl()))
                .recordStats()
                .build();
        return CaffeineCacheMetrics.monitor(meterRegistry, cache, "airports");
    }

    /**
     * Every Airport the Airport Provider found, answered flagged stale only when the Airport Provider fails
     * (ADR-0004). Its type differs from the cache's, so each one can be injected by type.
     */
    @Bean
    Cache<IcaoCode, Airport> lastKnownGoodStore(AirportCacheProperties properties, MeterRegistry meterRegistry) {
        Cache<IcaoCode, Airport> store = Caffeine.newBuilder()
                .maximumSize(properties.lastKnownGoodMaximumSize())
                .expireAfterWrite(properties.lastKnownGoodTtl())
                .recordStats()
                .build();
        return CaffeineCacheMetrics.monitor(meterRegistry, store, "airports-last-known-good");
    }

    @Bean
    AirportService airportService(
            AirportProvider airportProvider,
            Cache<IcaoCode, Optional<Airport>> airportCache,
            Cache<IcaoCode, Airport> lastKnownGoodStore) {
        return new AirportService(airportProvider, airportCache, lastKnownGoodStore);
    }
}
