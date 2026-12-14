package com.example.aviation.provider.aviationweather;

import com.example.aviation.domain.Airport;
import com.example.aviation.domain.AirportProvider;
import com.example.aviation.domain.AirportProviderException;
import com.example.aviation.domain.IcaoCode;
import io.github.resilience4j.retry.Retry;
import java.util.List;
import java.util.Optional;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClient;

/**
 * The aviationweather.gov Airport Provider: {@code GET {baseUrl}/api/data/airport?ids={ICAO}&format=json}.
 *
 * <p>Only the HTTP call is retried. The payload is mapped after it, so an invalid payload is answered at once.
 */
public class AviationWeatherAirportProvider implements AirportProvider {

    private static final ParameterizedTypeReference<List<AviationWeatherAirport>> AIRPORTS =
            new ParameterizedTypeReference<>() {};

    private final RestClient restClient;
    private final Retry retry;
    private final AviationWeatherAirportMapper mapper = new AviationWeatherAirportMapper();

    public AviationWeatherAirportProvider(RestClient restClient, Retry retry) {
        this.restClient = restClient;
        this.retry = retry;
    }

    @Override
    public Optional<Airport> findByIcao(IcaoCode icaoCode) {
        List<AviationWeatherAirport> items = fetch(icaoCode);
        try {
            return mapper.findAirport(icaoCode, items == null ? List.of() : items);
        } catch (InvalidPayloadException e) {
            throw new AirportProviderException.BadResponse("Invalid aviationweather.gov payload", e);
        }
    }

    private List<AviationWeatherAirport> fetch(IcaoCode icaoCode) {
        try {
            return retry.executeSupplier(() -> restClient.get()
                    .uri(uri -> uri.path("/api/data/airport")
                            .queryParam("ids", icaoCode.value())
                            .queryParam("format", "json")
                            .build())
                    .retrieve()
                    .body(AIRPORTS));
        } catch (HttpServerErrorException e) {
            throw new AirportProviderException.BadResponse("aviationweather.gov kept answering " + e.getStatusCode(), e);
        }
    }
}
