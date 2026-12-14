package com.example.aviation.domain;

import com.github.benmanes.caffeine.cache.Cache;
import java.util.Optional;

/** Looks up an Airport by ICAO Code, answering repeated lookups from a cache (ADR-0002). */
public class AirportService {

    private final AirportProvider airportProvider;
    private final Cache<IcaoCode, Airport> airports;

    public AirportService(AirportProvider airportProvider, Cache<IcaoCode, Airport> airports) {
        this.airportProvider = airportProvider;
        this.airports = airports;
    }

    public Optional<Airport> lookUp(IcaoCode icaoCode) {
        Airport cached = airports.getIfPresent(icaoCode);
        if (cached != null) {
            return Optional.of(cached);
        }
        Optional<Airport> airport = airportProvider.findByIcao(icaoCode);
        airport.ifPresent(found -> airports.put(icaoCode, found));
        return airport;
    }
}
