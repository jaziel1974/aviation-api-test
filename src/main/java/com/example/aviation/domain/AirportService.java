package com.example.aviation.domain;

import java.util.Optional;

/** Looks up an Airport by ICAO Code. */
public class AirportService {

    private final AirportProvider airportProvider;

    public AirportService(AirportProvider airportProvider) {
        this.airportProvider = airportProvider;
    }

    public Optional<Airport> lookUp(IcaoCode icaoCode) {
        return airportProvider.findByIcao(icaoCode);
    }
}
