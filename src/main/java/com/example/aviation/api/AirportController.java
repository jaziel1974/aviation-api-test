package com.example.aviation.api;

import com.example.aviation.domain.AirportLookup;
import com.example.aviation.domain.AirportService;
import com.example.aviation.domain.IcaoCode;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/api/v1/airports", produces = MediaType.APPLICATION_JSON_VALUE)
class AirportController {

    /** Present, as {@code true}, only on an Airport served from the last-known-good store (ADR-0004). */
    private static final String DATA_STALE_HEADER = "X-Data-Stale";

    private final AirportService airportService;
    private final Counter servedStale;

    AirportController(AirportService airportService, MeterRegistry meterRegistry) {
        this.airportService = airportService;
        this.servedStale = Counter.builder("airports.served.stale")
                .description("Airport responses served from the last-known-good store, flagged X-Data-Stale")
                .register(meterRegistry);
    }

    @GetMapping("/{icaoCode}")
    @Operation(summary = "Look up an Airport by its ICAO Code")
    @ApiResponse(
            responseCode = "200",
            description = "The Airport: fresh, or stale when the Airport Provider fails.",
            headers = @Header(
                    name = DATA_STALE_HEADER,
                    description = "`true` when the Airport is answered from the last-known-good store because the"
                            + " Airport Provider failed. Absent on a fresh Airport.",
                    schema = @Schema(type = "string", allowableValues = "true")),
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AirportResponse.class),
                    examples = @ExampleObject(name = "KJFK", value = OpenApiExamples.KJFK)))
    @ApiResponse(
            responseCode = "400",
            description = "The ICAO Code is not exactly four letters or digits. The Airport Provider is not asked.",
            content = @Content(
                    mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class),
                    examples = @ExampleObject(name = "Invalid ICAO Code", value = OpenApiExamples.INVALID_ICAO_CODE)))
    @ApiResponse(
            responseCode = "404",
            description = "No Airport exists for the ICAO Code.",
            content = @Content(
                    mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class),
                    examples = @ExampleObject(name = "Unknown ICAO Code", value = OpenApiExamples.AIRPORT_NOT_FOUND)))
    @ApiResponse(
            responseCode = "502",
            description = "The Airport Provider kept failing, or answered with data that could not be used, and the"
                    + " last-known-good store has no Airport for the ICAO Code.",
            content = @Content(
                    mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class),
                    examples = @ExampleObject(
                            name = "Airport Provider failing", value = OpenApiExamples.AIRPORT_PROVIDER_BAD_RESPONSE)))
    @ApiResponse(
            responseCode = "503",
            description = "The service is protecting the Airport Provider (circuit open or quota reached), or the"
                    + " Airport Provider refused the call, and the last-known-good store has no Airport for the ICAO"
                    + " Code.",
            headers = @Header(
                    name = HttpHeaders.RETRY_AFTER,
                    description = "Seconds to wait before trying again. Absent when the Airport Provider gave no wait.",
                    schema = @Schema(type = "integer", minimum = "1")),
            content = @Content(
                    mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class),
                    examples = @ExampleObject(
                            name = "Airport Provider unavailable", value = OpenApiExamples.AIRPORT_PROVIDER_UNAVAILABLE)))
    @ApiResponse(
            responseCode = "504",
            description = "The Airport Provider kept timing out, and the last-known-good store has no Airport for the"
                    + " ICAO Code.",
            content = @Content(
                    mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class),
                    examples = @ExampleObject(
                            name = "Airport Provider too slow", value = OpenApiExamples.AIRPORT_PROVIDER_TIMEOUT)))
    ResponseEntity<AirportResponse> lookUp(
            @Parameter(description = "The ICAO Code: exactly four letters or digits, in any case.", example = "KJFK")
            @PathVariable String icaoCode) {
        IcaoCode requested = new IcaoCode(icaoCode);
        return airportService.lookUp(requested)
                .map(this::toResponse)
                .orElseThrow(() -> new AirportNotFoundException(requested));
    }

    private ResponseEntity<AirportResponse> toResponse(AirportLookup lookup) {
        ResponseEntity.BodyBuilder response = ResponseEntity.ok();
        if (lookup.stale()) {
            response.header(DATA_STALE_HEADER, "true");
            servedStale.increment();
        }
        return response.body(AirportResponse.from(lookup.airport()));
    }
}
