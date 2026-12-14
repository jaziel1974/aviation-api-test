package com.example.aviation.domain;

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

    /** The Airport Provider answered, but the answer could not be used: a 5xx after retries or an invalid payload. */
    public static final class BadResponse extends AirportProviderException {

        public BadResponse(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
