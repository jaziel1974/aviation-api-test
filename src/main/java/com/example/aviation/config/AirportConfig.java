package com.example.aviation.config;

import com.example.aviation.domain.Airport;
import com.example.aviation.domain.AirportProvider;
import com.example.aviation.domain.AirportService;
import com.example.aviation.domain.IcaoCode;
import com.example.aviation.provider.aviationweather.AviationWeatherAirportProvider;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Expiry;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.cache.CaffeineCacheMetrics;
import java.util.Optional;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
class AirportConfig {

    @Bean
    AirportProvider airportProvider(RestClient.Builder restClientBuilder, AviationWeatherProperties properties) {
        return new AviationWeatherAirportProvider(restClientBuilder.baseUrl(properties.baseUrl()).build());
    }

    /** Found Airports and not-found results share one bounded cache, each kept for its own TTL. */
    @Bean
    Cache<IcaoCode, Optional<Airport>> airportCache(AirportCacheProperties properties, MeterRegistry meterRegistry) {
        Cache<IcaoCode, Optional<Airport>> cache = Caffeine.newBuilder()
                .maximumSize(properties.maximumSize())
                .expireAfter(Expiry.<IcaoCode, Optional<Airport>>writing((icaoCode, airport) ->
                        airport.isPresent() ? properties.foundTtl() : properties.notFoundTtl()))
                .recordStats()
                .build();
        return CaffeineCacheMetrics.monitor(meterRegistry, cache, "airports");
    }

    @Bean
    AirportService airportService(AirportProvider airportProvider, Cache<IcaoCode, Optional<Airport>> airportCache) {
        return new AirportService(airportProvider, airportCache);
    }
}
