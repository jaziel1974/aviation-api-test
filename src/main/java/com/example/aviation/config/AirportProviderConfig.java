package com.example.aviation.config;

import com.example.aviation.domain.AirportProvider;
import com.example.aviation.domain.AirportService;
import com.example.aviation.provider.aviationweather.AviationWeatherAirportProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
class AirportProviderConfig {

    @Bean
    AirportProvider airportProvider(RestClient.Builder restClientBuilder, AviationWeatherProperties properties) {
        return new AviationWeatherAirportProvider(restClientBuilder.baseUrl(properties.baseUrl()).build());
    }

    @Bean
    AirportService airportService(AirportProvider airportProvider) {
        return new AirportService(airportProvider);
    }
}
