package com.example.aviation.provider.aviationweather;

import com.example.aviation.domain.Airport;
import com.example.aviation.domain.AirportProvider;
import com.example.aviation.domain.AirportProviderException;
import com.example.aviation.domain.IcaoCode;
import io.github.resilience4j.retry.Retry;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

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
        } catch (ResourceAccessException e) {
            if (isTimeout(e)) {
                throw new AirportProviderException.Timeout("aviationweather.gov kept timing out", e);
            }
            throw new AirportProviderException.BadResponse("aviationweather.gov kept failing with an I/O error", e);
        } catch (HttpClientErrorException.TooManyRequests e) {
            throw new AirportProviderException.Unavailable(
                    "aviationweather.gov quota exhausted", e, retryAfter(e.getResponseHeaders()));
        } catch (RestClientException e) {
            // Anything else the RestClient raises, such as an unreadable body: never retried.
            throw new AirportProviderException.BadResponse("Unusable aviationweather.gov response", e);
        }
    }

    /** The provider's {@code Retry-After} in delta-seconds; empty when absent or in another form. */
    private static Optional<Duration> retryAfter(HttpHeaders headers) {
        String value = headers == null ? null : headers.getFirst(HttpHeaders.RETRY_AFTER);
        if (value == null || !value.trim().matches("\\d{1,9}")) {
            return Optional.empty();
        }
        return Optional.of(Duration.ofSeconds(Long.parseLong(value.trim())));
    }

    /** By the cause, not the message: the JDK HttpClient throws HttpTimeoutException, socket clients a socket one. */
    private static boolean isTimeout(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof HttpTimeoutException || cause instanceof SocketTimeoutException) {
                return true;
            }
        }
        return false;
    }
}
