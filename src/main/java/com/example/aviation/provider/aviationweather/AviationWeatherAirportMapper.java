package com.example.aviation.provider.aviationweather;

import com.example.aviation.domain.Airport;
import com.example.aviation.domain.IcaoCode;
import com.example.aviation.domain.Location;
import com.example.aviation.domain.Runway;
import com.example.aviation.domain.Surface;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Maps the aviationweather.gov airport response to an Airport. */
class AviationWeatherAirportMapper {

    private static final Logger log = LoggerFactory.getLogger(AviationWeatherAirportMapper.class);

    /** {@code <length>x<width>} in feet, e.g. {@code 12079x200}. */
    private static final Pattern DIMENSION = Pattern.compile("^(\\d{1,6})x(\\d{1,6})$");

    /**
     * Picks the item whose {@code icaoId} matches the requested ICAO Code, ignoring the provider's case. Empty when
     * none matches.
     *
     * @throws InvalidPayloadException when the matching item has no {@code name}, or when nothing matches and an
     *     item has no {@code icaoId} (it may be the requested Airport, so "not found" would be a guess)
     */
    Optional<Airport> findAirport(IcaoCode requested, List<AviationWeatherAirport> items) {
        Optional<AviationWeatherAirport> match = items.stream()
                .filter(item -> requested.value().equals(icaoIdOf(item)))
                .findFirst();
        if (match.isEmpty() && items.stream().anyMatch(item -> icaoIdOf(item) == null)) {
            throw new InvalidPayloadException("Airport item without icaoId");
        }
        return match.map(AviationWeatherAirportMapper::toAirport);
    }

    private static Airport toAirport(AviationWeatherAirport item) {
        if (isBlank(item.name())) {
            throw new InvalidPayloadException("Airport item without name");
        }
        return new Airport(
                new IcaoCode(icaoIdOf(item)),
                blankToNull(item.iataId()),
                item.name().trim(),
                new Location(item.lat(), item.lon(), item.elev(), item.country(), item.state()),
                item.runways() == null
                        ? List.of()
                        : item.runways().stream().map(AviationWeatherAirportMapper::toRunway).toList());
    }

    /** The item's {@code icaoId}, trimmed and in upper case; null when missing. */
    private static String icaoIdOf(AviationWeatherAirport item) {
        return isBlank(item.icaoId()) ? null : item.icaoId().trim().toUpperCase(Locale.ROOT);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String blankToNull(String value) {
        return isBlank(value) ? null : value.trim();
    }

    private static Runway toRunway(AviationWeatherRunway runway) {
        Matcher dimension = DIMENSION.matcher(runway.dimension() == null ? "" : runway.dimension());
        boolean parseable = dimension.matches();
        return new Runway(
                runway.id(),
                parseable ? Integer.valueOf(dimension.group(1)) : null,
                parseable ? Integer.valueOf(dimension.group(2)) : null,
                toSurface(runway));
    }

    private static Surface toSurface(AviationWeatherRunway runway) {
        String code = runway.surface() == null ? "" : runway.surface();
        return switch (code) {
            case "A" -> Surface.ASPHALT;
            case "C" -> Surface.CONCRETE;
            default -> {
                log.warn("Unrecognised runway surface code '{}' on runway {}; mapped to UNKNOWN", code, runway.id());
                yield Surface.UNKNOWN;
            }
        };
    }
}
