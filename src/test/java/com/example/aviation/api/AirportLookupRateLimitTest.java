package com.example.aviation.api;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.wiremock.spring.EnableWireMock;

/**
 * The proactive limit towards the Airport Provider (ADR-0006), in a context of its own: here the limiter allows only
 * 1 call per hour, which would break every other test.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@EnableWireMock
@TestPropertySource(properties = {
    "resilience4j.ratelimiter.instances.aviationweather.limit-for-period=1",
    "resilience4j.ratelimiter.instances.aviationweather.limit-refresh-period=1h"
})
class AirportLookupRateLimitTest {

    @Autowired
    TestRestTemplate http;

    @Test
    void refusesToAskTheAirportProviderBeyondTheLimitAndSaysWhenToRetry() throws Exception {
        stubFor(get(urlPathEqualTo("/api/data/airport")).withQueryParam("ids", equalTo("KJFK"))
                .willReturn(aResponse().withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody(fixture("kjfk.json"))));
        stubFor(get(urlPathEqualTo("/api/data/airport")).withQueryParam("ids", equalTo("SBGR"))
                .willReturn(aResponse().withStatus(204)));
        assertThat(http.getForEntity("/api/v1/airports/KJFK", String.class).getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<String> response = http.getForEntity("/api/v1/airports/SBGR", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(response.getBody()).contains("\"detail\":\"The Airport Provider is unavailable. Try again later.\"");
        assertThat(response.getHeaders().get("Retry-After"))
                .singleElement()
                .satisfies(retryAfter -> assertThat(Integer.parseInt(retryAfter)).isBetween(1, 3600));
        verify(0, getRequestedFor(urlPathEqualTo("/api/data/airport")).withQueryParam("ids", equalTo("SBGR")));
    }

    private static String fixture(String name) throws IOException {
        try (InputStream in = AirportLookupRateLimitTest.class.getResourceAsStream("/provider/aviationweather/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
