package com.example.aviation.provider.aviationweather;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/** One item of the aviationweather.gov airport response. Cryptic fields (owner, tower, beacon, freqs…) are dropped. */
@JsonIgnoreProperties(ignoreUnknown = true)
record AviationWeatherAirport(
        String icaoId,
        String iataId,
        String name,
        String state,
        String country,
        Double lat,
        Double lon,
        Integer elev,
        List<AviationWeatherRunway> runways) {
}
