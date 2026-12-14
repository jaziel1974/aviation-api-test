package com.example.aviation.config;

import com.example.aviation.domain.Airport;
import com.example.aviation.domain.AirportProvider;
import com.example.aviation.domain.AirportService;
import com.example.aviation.domain.IcaoCode;
import com.example.aviation.provider.aviationweather.AviationWeatherAirportProvider;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
class AirportConfig {

    @Bean
    AirportProvider airportProvider(RestClient.Builder restClientBuilder, AviationWeatherProperties properties) {
        return new AviationWeatherAirportProvider(restClientBuilder.baseUrl(properties.baseUrl()).build());
    }

    @Bean
    Cache<IcaoCode, Airport> airportCache() {
        return Caffeine.newBuilder().build();
    }

    @Bean
    AirportService airportService(AirportProvider airportProvider, Cache<IcaoCode, Airport> airportCache) {
        return new AirportService(airportProvider, airportCache);
    }
}
