package com.example.aviation.api;

import com.example.aviation.domain.IcaoCode;

/** No Airport exists for a well-formed ICAO Code. */
class AirportNotFoundException extends RuntimeException {

    AirportNotFoundException(IcaoCode icaoCode) {
        super("No Airport was found for ICAO Code " + icaoCode.value() + ".");
    }
}
