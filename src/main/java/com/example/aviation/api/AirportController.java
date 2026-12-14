package com.example.aviation.api;

import com.example.aviation.domain.AirportService;
import com.example.aviation.domain.IcaoCode;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/api/v1/airports", produces = MediaType.APPLICATION_JSON_VALUE)
class AirportController {

    private final AirportService airportService;

    AirportController(AirportService airportService) {
        this.airportService = airportService;
    }

    @GetMapping("/{icaoCode}")
    AirportResponse lookUp(@PathVariable String icaoCode) {
        IcaoCode requested = new IcaoCode(icaoCode);
        return airportService.lookUp(requested)
                .map(AirportResponse::from)
                .orElseThrow(() -> new AirportNotFoundException(requested));
    }
}
