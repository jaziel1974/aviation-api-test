package com.example.aviation.domain;

/**
 * A found Airport, and whether it is stale: served from the last-known-good store because the Airport Provider failed
 * (ADR-0004), rather than fresh from the Airport Provider or the cache.
 */
public record AirportLookup(Airport airport, boolean stale) {

    static AirportLookup fresh(Airport airport) {
        return new AirportLookup(airport, false);
    }

    static AirportLookup stale(Airport airport) {
        return new AirportLookup(airport, true);
    }
}
