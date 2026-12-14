package com.example.aviation.api;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.client.MappingBuilder;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/** Shared by the HTTP-seam tests: the WireMock Airport Provider and the Problem Details contract. */
final class AirportApiTestSupport {

    private AirportApiTestSupport() {
    }

    /**
     * Asserts the response is RFC 9457 Problem Details with exactly the agreed members, and nothing else.
     *
     * @return the body, for assertions on {@code detail}
     */
    static Map<String, Object> assertProblemDetails(
            ResponseEntity<String> response, HttpStatus status, String instance) throws Exception {
        assertThat(response.getStatusCode()).isEqualTo(status);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        Map<String, Object> body = new ObjectMapper().readValue(response.getBody(), new TypeReference<>() {});
        assertThat(body).containsOnlyKeys("type", "title", "status", "detail", "instance");
        assertThat(body.get("type")).isEqualTo("about:blank");
        assertThat(body.get("title")).isEqualTo(status.getReasonPhrase());
        assertThat(body.get("status")).isEqualTo(status.value());
        assertThat((String) body.get("detail")).isNotBlank();
        assertThat(body.get("instance")).isEqualTo(instance);
        return body;
    }

    /** The Airport Provider answers a lookup of {@code icaoCode} with {@code response}. */
    static void airportProviderAnswers(String icaoCode, ResponseDefinitionBuilder response) {
        stubFor(airportLookup(icaoCode).willReturn(response));
    }

    /** The Airport Provider request that looks up {@code icaoCode}. */
    static MappingBuilder airportLookup(String icaoCode) {
        return get(urlPathEqualTo("/api/data/airport"))
                .withQueryParam("ids", equalTo(icaoCode))
                .withQueryParam("format", equalTo("json"));
    }

    static ResponseDefinitionBuilder json(String body) {
        return aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody(body);
    }

    static String fixture(String name) throws IOException {
        try (InputStream in = AirportApiTestSupport.class.getResourceAsStream("/provider/aviationweather/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
