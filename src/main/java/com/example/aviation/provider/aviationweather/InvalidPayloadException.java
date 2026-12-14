package com.example.aviation.provider.aviationweather;

/** The aviationweather.gov response cannot be turned into an Airport. */
class InvalidPayloadException extends RuntimeException {

    InvalidPayloadException(String message) {
        super(message);
    }
}
