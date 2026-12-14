package com.example.aviation.domain;

/** Raised when a value is not a well-formed ICAO Code. */
public class InvalidIcaoCodeException extends RuntimeException {

    public InvalidIcaoCodeException() {
        super("Not exactly four letters or digits");
    }
}
