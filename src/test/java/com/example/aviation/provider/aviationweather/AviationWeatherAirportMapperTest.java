package com.example.aviation.provider.aviationweather;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.aviation.domain.Airport;
import com.example.aviation.domain.IcaoCode;
import com.example.aviation.domain.Location;
import com.example.aviation.domain.Runway;
import com.example.aviation.domain.Surface;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class AviationWeatherAirportMapperTest {

    private final AviationWeatherAirportMapper mapper = new AviationWeatherAirportMapper();

    @Test
    void selectsTheItemWhoseIcaoIdMatchesIgnoringCase() {
        List<AviationWeatherAirport> items = List.of(
                providerAirport("KLGA", "NEW YORK/LAGUARDIA"),
                providerAirport("KJFK", "NEW YORK/JOHN F KENNEDY INTL"));

        Airport airport = mapper.findAirport(new IcaoCode("kjfk"), items).orElseThrow();

        assertThat(airport.name()).isEqualTo("NEW YORK/JOHN F KENNEDY INTL");
    }

    @Test
    void ignoresTheCrypticFields() throws IOException {
        List<AviationWeatherAirport> items;
        try (InputStream kjfk = getClass().getResourceAsStream("/provider/aviationweather/kjfk.json")) {
            // A plain ObjectMapper fails on unknown properties, unlike Spring Boot's.
            items = new ObjectMapper().readValue(kjfk, new TypeReference<>() {});
        }

        Airport airport = mapper.findAirport(new IcaoCode("KJFK"), items).orElseThrow();

        assertThat(airport.name()).isEqualTo("NEW YORK/JOHN F KENNEDY INTL");
        assertThat(airport.runways()).hasSize(4);
    }

    @Test
    void givesTheIcaoCodeInUpperCase() {
        List<AviationWeatherAirport> items = List.of(providerAirport("kjfk ", "NEW YORK/JOHN F KENNEDY INTL"));

        Airport airport = mapper.findAirport(new IcaoCode("KJFK"), items).orElseThrow();

        assertThat(airport.icaoCode().value()).isEqualTo("KJFK");
    }

    @Test
    void trimsTheNameAndMapsTheLocation() {
        AviationWeatherAirport item = providerAirport("KJFK", "JFK", "NEW YORK/JOHN F KENNEDY INTL ", List.of());

        Airport airport = mapper.findAirport(new IcaoCode("KJFK"), List.of(item)).orElseThrow();

        assertThat(airport.name()).isEqualTo("NEW YORK/JOHN F KENNEDY INTL");
        assertThat(airport.location()).isEqualTo(new Location(40.6399, -73.7787, 4, "US", "NY"));
    }

    @Test
    void givesNoRunwaysWhenTheRunwaysFieldIsMissing() {
        AviationWeatherAirport item = providerAirport("KJFK", "JFK", "NEW YORK/JOHN F KENNEDY INTL", null);

        Airport airport = mapper.findAirport(new IcaoCode("KJFK"), List.of(item)).orElseThrow();

        assertThat(airport.runways()).isEmpty();
    }

    @Test
    void turnsABlankIataIdIntoNull() {
        AviationWeatherAirport noIata = providerAirport("SDCO", "  ", "SOROCABA", List.of());

        Airport airport = mapper.findAirport(new IcaoCode("SDCO"), List.of(noIata)).orElseThrow();

        assertThat(airport.iataCode()).isNull();
    }

    @Test
    void parsesTheDimensionIntoLengthAndWidthInFeet() {
        Runway runway = mapRunway(new AviationWeatherRunway("04L/22R", "12079x200", "A"));

        assertThat(runway.lengthFeet()).isEqualTo(12079);
        assertThat(runway.widthFeet()).isEqualTo(200);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"12079", "12079x", "x200", "abcx200", "12079x200x50", "12079 by 200"})
    void givesNullLengthAndWidthForAnUnparseableDimension(String dimension) {
        Runway runway = mapRunway(new AviationWeatherRunway("04L/22R", dimension, "A"));

        assertThat(runway.designator()).isEqualTo("04L/22R");
        assertThat(runway.lengthFeet()).isNull();
        assertThat(runway.widthFeet()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"C, CONCRETE", "A, ASPHALT"})
    void mapsKnownSurfaceCodes(String code, Surface expected) {
        Runway runway = mapRunway(new AviationWeatherRunway("04L/22R", "12079x200", code));

        assertThat(runway.surface()).isEqualTo(expected);
    }

    @Test
    void mapsAnUnknownSurfaceCodeToUnknownAndWarns(CapturedOutput output) {
        Runway runway = mapRunway(new AviationWeatherRunway("04L/22R", "12079x200", "Q"));

        assertThat(runway.surface()).isEqualTo(Surface.UNKNOWN);
        assertThat(output).containsPattern("WARN.*surface.*\\bQ\\b");
    }

    @ParameterizedTest
    @NullAndEmptySource
    void mapsAMissingSurfaceCodeToUnknown(String code) {
        Runway runway = mapRunway(new AviationWeatherRunway("04L/22R", "12079x200", code));

        assertThat(runway.surface()).isEqualTo(Surface.UNKNOWN);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "   ")
    void treatsAMissingNameAsAnInvalidPayload(String name) {
        List<AviationWeatherAirport> items = List.of(providerAirport("KJFK", name));

        assertThatThrownBy(() -> mapper.findAirport(new IcaoCode("KJFK"), items))
                .isInstanceOf(InvalidPayloadException.class);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "   ")
    void treatsAMissingIcaoIdAsAnInvalidPayload(String icaoId) {
        List<AviationWeatherAirport> items = List.of(providerAirport(icaoId, "NEW YORK/JOHN F KENNEDY INTL"));

        assertThatThrownBy(() -> mapper.findAirport(new IcaoCode("KJFK"), items))
                .isInstanceOf(InvalidPayloadException.class);
    }

    @Test
    void ignoresAnItemWithoutIcaoIdWhenAnotherItemMatches() {
        List<AviationWeatherAirport> items = List.of(
                providerAirport(null, "JUNK"),
                providerAirport("KJFK", "NEW YORK/JOHN F KENNEDY INTL"));

        Airport airport = mapper.findAirport(new IcaoCode("KJFK"), items).orElseThrow();

        assertThat(airport.name()).isEqualTo("NEW YORK/JOHN F KENNEDY INTL");
    }

    @Test
    void findsNothingWhenNoItemMatches() {
        List<AviationWeatherAirport> items = List.of(providerAirport("KLGA", "NEW YORK/LAGUARDIA"));

        assertThat(mapper.findAirport(new IcaoCode("KJFK"), items)).isEmpty();
    }

    private Runway mapRunway(AviationWeatherRunway runway) {
        AviationWeatherAirport item = providerAirport("KJFK", "JFK", "NEW YORK/JOHN F KENNEDY INTL", List.of(runway));
        return mapper.findAirport(new IcaoCode("KJFK"), List.of(item)).orElseThrow().runways().getFirst();
    }

    private static AviationWeatherAirport providerAirport(String icaoId, String name) {
        return providerAirport(icaoId, "JFK", name, List.of());
    }

    /** An Airport Provider item located at KJFK; only the arguments vary between tests. */
    private static AviationWeatherAirport providerAirport(
            String icaoId, String iataId, String name, List<AviationWeatherRunway> runways) {
        return new AviationWeatherAirport(icaoId, iataId, name, "NY", "US", 40.6399, -73.7787, 4, runways);
    }
}
