package com.example.aviation.domain;

import com.github.benmanes.caffeine.cache.Cache;
import java.util.Optional;

/**
 * Looks up an Airport by ICAO Code, answering repeated lookups from a cache (ADR-0002). The cache holds the result
 * of each lookup: the Airport, or empty when the Airport Provider has no Airport for the ICAO Code.
 */
public class AirportService {

    private final AirportProvider airportProvider;
    private final Cache<IcaoCode, Optional<Airport>> airportCache;

    public AirportService(AirportProvider airportProvider, Cache<IcaoCode, Optional<Airport>> airportCache) {
        this.airportProvider = airportProvider;
        this.airportCache = airportCache;
    }

    public Optional<Airport> lookUp(IcaoCode icaoCode) {
        Optional<Airport> cached = airportCache.getIfPresent(icaoCode);
        if (cached != null) {
            return cached;
        }
        // Not Cache.get(key, loader): its loader runs inside a synchronized block, and a blocking Airport Provider
        // call there would pin the virtual thread (ADR-0003). Two concurrent misses may both ask the provider.
        Optional<Airport> result = airportProvider.findByIcao(icaoCode);
        airportCache.put(icaoCode, result);
        return result;
    }
}
