package com.example.aviation.api;

import com.example.aviation.domain.IcaoCode;

/** No Airport exists for a well-formed ICAO Code. */
class AirportNotFoundException extends RuntimeException {

    private final IcaoCode icaoCode;

    AirportNotFoundException(IcaoCode icaoCode) {
        super("No Airport for ICAO Code " + icaoCode.value());
        this.icaoCode = icaoCode;
    }

    IcaoCode icaoCode() {
        return icaoCode;
    }
}
