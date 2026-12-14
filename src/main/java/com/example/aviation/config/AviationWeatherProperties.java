package com.example.aviation.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Settings for the aviationweather.gov Airport Provider. */
@ConfigurationProperties("aviation.provider.aviationweather")
public record AviationWeatherProperties(String baseUrl) {
}
