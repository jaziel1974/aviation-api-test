package com.example.aviation.domain;

import java.util.List;

/** An aerodrome identified by an ICAO Code. {@code iataCode} is null when the Airport has none. */
public record Airport(IcaoCode icaoCode, String iataCode, String name, Location location, List<Runway> runways) {

    public Airport {
        runways = List.copyOf(runways);
    }
}
