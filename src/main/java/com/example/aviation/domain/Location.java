package com.example.aviation.domain;

/** Where an Airport sits. {@code region} is null when unknown. */
public record Location(Double latitude, Double longitude, Integer elevationMeters, String country, String region) {
}
