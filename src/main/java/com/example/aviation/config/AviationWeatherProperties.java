package com.example.aviation.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings for the aviationweather.gov Airport Provider. Invalid settings stop the service at startup rather than at
 * the first lookup.
 *
 * @param baseUrl where the Airport Provider is reached
 * @param connectTimeout how long one attempt waits to connect
 * @param readTimeout how long one attempt waits for the answer once connected
 */
@ConfigurationProperties("aviation.provider.aviationweather")
public record AviationWeatherProperties(String baseUrl, Duration connectTimeout, Duration readTimeout) {

    public AviationWeatherProperties {
        requirePositive(connectTimeout, "aviation.provider.aviationweather.connect-timeout");
        requirePositive(readTimeout, "aviation.provider.aviationweather.read-timeout");
    }

    private static void requirePositive(Duration timeout, String property) {
        if (timeout == null || timeout.isNegative() || timeout.isZero()) {
            throw new IllegalArgumentException(property + " must be a positive duration, was " + timeout);
        }
    }
}
