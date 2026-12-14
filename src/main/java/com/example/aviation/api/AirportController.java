package com.example.aviation.api;

import com.example.aviation.domain.AirportLookup;
import com.example.aviation.domain.AirportService;
import com.example.aviation.domain.IcaoCode;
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
    static final String DATA_STALE_HEADER = "X-Data-Stale";

    private final AirportService airportService;

    AirportController(AirportService airportService) {
        this.airportService = airportService;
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
        }
        return response.body(AirportResponse.from(lookup.airport()));
    }
}
