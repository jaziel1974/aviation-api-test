package com.example.aviation.api;

import com.example.aviation.domain.InvalidIcaoCodeException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Turns the service's own errors into RFC 9457 Problem Details. Framework errors (unknown path, wrong method, ...)
 * are handled first by Spring's Problem Details handler ({@code spring.mvc.problemdetails.enabled}).
 */
@RestControllerAdvice
class ProblemDetailsAdvice {

    private static final Logger log = LoggerFactory.getLogger(ProblemDetailsAdvice.class);

    @ExceptionHandler
    ProblemDetail invalidIcaoCode(InvalidIcaoCodeException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    @ExceptionHandler
    ProblemDetail airportNotFound(AirportNotFoundException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, exception.getMessage());
    }

    /** Anything else: logged in full here, never described in the response. */
    @ExceptionHandler
    ProblemDetail unexpected(Exception exception) {
        log.error("Unexpected error while handling the request", exception);
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.INTERNAL_SERVER_ERROR, "The request could not be completed because of an unexpected error.");
    }
}
