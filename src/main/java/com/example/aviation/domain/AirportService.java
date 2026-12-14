package com.example.aviation.domain;

import com.github.benmanes.caffeine.cache.Cache;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Looks up an Airport by ICAO Code, answering repeated lookups from a cache (ADR-0002) and Airport Provider failures
 * from a last-known-good store (ADR-0004).
 *
 * <p>The cache holds the result of each lookup: the Airport, or empty when the Airport Provider has no Airport for the
 * ICAO Code. The last-known-good store holds every Airport the Airport Provider found, for longer, and is read only
 * when the Airport Provider fails. A not-found result never falls back to it.
 */
public class AirportService {

    private static final Logger log = LoggerFactory.getLogger(AirportService.class);

    private final AirportProvider airportProvider;
    private final Cache<IcaoCode, Optional<Airport>> airportCache;
    private final Cache<IcaoCode, Airport> lastKnownGoodStore;

    public AirportService(
            AirportProvider airportProvider,
            Cache<IcaoCode, Optional<Airport>> airportCache,
            Cache<IcaoCode, Airport> lastKnownGoodStore) {
        this.airportProvider = airportProvider;
        this.airportCache = airportCache;
        this.lastKnownGoodStore = lastKnownGoodStore;
    }

    /**
     * @return the Airport, fresh or stale, or empty when the Airport Provider has no Airport for the ICAO Code
     * @throws AirportProviderException when the Airport Provider fails and the last-known-good store has no Airport
     *     for the ICAO Code
     */
    public Optional<AirportLookup> lookUp(IcaoCode icaoCode) {
        Optional<Airport> cached = airportCache.getIfPresent(icaoCode);
        if (cached != null) {
            return cached.map(AirportLookup::fresh);
        }
        // Not Cache.get(key, loader): its loader runs inside a synchronized block, and a blocking Airport Provider
        // call there would pin the virtual thread (ADR-0003). Two concurrent misses may both ask the provider.
        Optional<Airport> result;
        try {
            result = airportProvider.findByIcao(icaoCode);
        } catch (AirportProviderException failure) {
            Airport lastKnownGood = lastKnownGoodStore.getIfPresent(icaoCode);
            if (lastKnownGood == null) {
                throw failure;
            }
            // The stale answer hides the failure from the consumer, and so from the error handler: log it here.
            // Never written to the cache, which would serve it as fresh.
            log.warn("Answering {} from the last-known-good store: {}", icaoCode.value(), failure.toString());
            return Optional.of(AirportLookup.stale(lastKnownGood));
        }
        airportCache.put(icaoCode, result);
        result.ifPresent(airport -> lastKnownGoodStore.put(icaoCode, airport));
        return result.map(AirportLookup::fresh);
    }
}
