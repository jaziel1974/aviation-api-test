package com.example.aviation.api;

import com.example.aviation.domain.AirportProviderException;
import com.example.aviation.domain.InvalidIcaoCodeException;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Turns every error into RFC 9457 Problem Details: framework errors (unknown path, wrong method, ...) through the
 * inherited handlers, the service's own errors through the handlers below.
 *
 * <p>One advice for both, so the handler closest to the thrown type wins. With Spring Boot's separate Problem Details
 * advice, which runs first and also matches on causes, an Airport Provider failure caused by a framework exception
 * (such as an unreadable payload) was claimed by it, rethrown, and never reached these handlers.
 *
 * <p>Every {@code detail} of the service's own errors is written here for the consumer, never taken from an
 * exception message. Framework errors keep Spring's own {@code detail}.
 */
@RestControllerAdvice
class ProblemDetailsAdvice extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ProblemDetailsAdvice.class);

    @ExceptionHandler
    ProblemDetail invalidIcaoCode(InvalidIcaoCodeException exception) {
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "The ICAO Code must be exactly four letters or digits.");
    }

    @ExceptionHandler
    ProblemDetail airportNotFound(AirportNotFoundException exception) {
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.NOT_FOUND, "No Airport was found for ICAO Code " + exception.icaoCode().value() + ".");
    }

    @ExceptionHandler
    ProblemDetail airportProviderBadResponse(AirportProviderException.BadResponse exception) {
        log.warn("The Airport Provider returned a response that could not be used", exception);
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_GATEWAY, "The Airport Provider returned a response that could not be used. Try again later.");
    }

    @ExceptionHandler
    ResponseEntity<ProblemDetail> airportProviderUnavailable(AirportProviderException.Unavailable exception) {
        log.warn("The Airport Provider is unavailable", exception);
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.SERVICE_UNAVAILABLE, "The Airport Provider is unavailable. Try again later.");
        ResponseEntity.BodyBuilder response = ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE);
        exception.retryAfter().ifPresent(wait -> response.header(HttpHeaders.RETRY_AFTER, wholeSeconds(wait)));
        return response.body(problem);
    }

    @ExceptionHandler
    ProblemDetail airportProviderTimeout(AirportProviderException.Timeout exception) {
        log.warn("The Airport Provider did not answer in time", exception);
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.GATEWAY_TIMEOUT, "The Airport Provider did not answer in time. Try again later.");
    }

    /** {@code Retry-After} in whole seconds, rounded up so a consumer never comes back too early, and at least 1. */
    private static String wholeSeconds(Duration wait) {
        long seconds = wait.toSeconds() + (wait.getNano() > 0 ? 1 : 0);
        return String.valueOf(Math.max(1, seconds));
    }

    /** Anything else: logged in full here, never described in the response. */
    @ExceptionHandler
    ProblemDetail unexpected(Exception exception) {
        log.error("Unexpected error while handling the request", exception);
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.INTERNAL_SERVER_ERROR, "The request could not be completed because of an unexpected error.");
    }
}
