package com.example.aviation.api;

import com.example.aviation.domain.AirportLookup;
import com.example.aviation.domain.AirportService;
import com.example.aviation.domain.IcaoCode;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.http.MediaType;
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
    ResponseEntity<AirportResponse> lookUp(@PathVariable String icaoCode) {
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
