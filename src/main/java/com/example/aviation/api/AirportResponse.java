package com.example.aviation.api;

import com.example.aviation.domain.Airport;
import com.example.aviation.domain.Location;
import com.example.aviation.domain.Runway;
import com.example.aviation.domain.Surface;
import java.util.List;

/** The public JSON representation of an Airport. */
record AirportResponse(
        String icaoCode,
        String iataCode,
        String name,
        LocationResponse location,
        List<RunwayResponse> runways) {

    static AirportResponse from(Airport airport) {
        return new AirportResponse(
                airport.icaoCode().value(),
                airport.iataCode(),
                airport.name(),
                LocationResponse.from(airport.location()),
                airport.runways().stream().map(RunwayResponse::from).toList());
    }

    record LocationResponse(
            Double latitude, Double longitude, Integer elevationMeters, String country, String region) {

        static LocationResponse from(Location location) {
            return new LocationResponse(
                    location.latitude(),
                    location.longitude(),
                    location.elevationMeters(),
                    location.country(),
                    location.region());
        }
    }

    record RunwayResponse(String designator, Integer lengthFeet, Integer widthFeet, Surface surface) {

        static RunwayResponse from(Runway runway) {
            return new RunwayResponse(runway.designator(), runway.lengthFeet(), runway.widthFeet(), runway.surface());
        }
    }
}
