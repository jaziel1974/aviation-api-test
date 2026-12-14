package com.example.aviation.domain;

/** Raised when a value is not a well-formed ICAO Code. */
public class InvalidIcaoCodeException extends RuntimeException {

    public InvalidIcaoCodeException() {
        super("The ICAO Code must be exactly four letters or digits.");
    }
}
