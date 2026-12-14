package com.example.aviation.domain;

import java.time.Duration;
import java.util.Optional;

/**
 * The Airport Provider could not answer a lookup: neither an Airport nor "not found". Catch this type to handle every
 * Airport Provider failure at once; each subtype says what went wrong.
 *
 * <p>The message is for logs only and is never shown to a consumer.
 */
public abstract sealed class AirportProviderException extends RuntimeException {

    private AirportProviderException(String message, Throwable cause) {
        super(message, cause);
    }

    /** The Airport Provider cannot be asked now, for example because its quota is exhausted. */
    public static final class Unavailable extends AirportProviderException {

        private final Optional<Duration> retryAfter;

        public Unavailable(String message, Throwable cause, Optional<Duration> retryAfter) {
            super(message, cause);
            this.retryAfter = retryAfter;
        }

        /** How long to wait before asking again, when known. */
        public Optional<Duration> retryAfter() {
            return retryAfter;
        }
    }

    /** The Airport Provider kept answering too slowly: a timeout on every attempt. */
    public static final class Timeout extends AirportProviderException {

        public Timeout(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /**
     * No usable answer came from the Airport Provider: a 5xx or an I/O error other than a timeout after retries, or
     * an invalid payload.
     */
    public static final class BadResponse extends AirportProviderException {

        public BadResponse(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
