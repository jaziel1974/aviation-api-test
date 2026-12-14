package com.example.aviation.provider.aviationweather;

import com.example.aviation.domain.Airport;
import com.example.aviation.domain.AirportProvider;
import com.example.aviation.domain.AirportProviderException;
import com.example.aviation.domain.IcaoCode;
import java.util.List;
import java.util.Optional;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.web.client.RestClient;

/** The aviationweather.gov Airport Provider: {@code GET {baseUrl}/api/data/airport?ids={ICAO}&format=json}. */
public class AviationWeatherAirportProvider implements AirportProvider {

    private static final ParameterizedTypeReference<List<AviationWeatherAirport>> AIRPORTS =
            new ParameterizedTypeReference<>() {};

    private final RestClient restClient;
    private final AviationWeatherAirportMapper mapper = new AviationWeatherAirportMapper();

    public AviationWeatherAirportProvider(RestClient restClient) {
        this.restClient = restClient;
    }

    @Override
    public Optional<Airport> findByIcao(IcaoCode icaoCode) {
        List<AviationWeatherAirport> items = restClient.get()
                .uri(uri -> uri.path("/api/data/airport")
                        .queryParam("ids", icaoCode.value())
                        .queryParam("format", "json")
                        .build())
                .retrieve()
                .body(AIRPORTS);
        try {
            return mapper.findAirport(icaoCode, items == null ? List.of() : items);
        } catch (InvalidPayloadException e) {
            throw new AirportProviderException.BadResponse("Invalid aviationweather.gov payload", e);
        }
    }
}
