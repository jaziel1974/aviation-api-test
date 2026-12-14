package com.example.aviation.api;

import static com.example.aviation.api.AirportApiTestSupport.airportProviderAnswers;
import static com.example.aviation.api.AirportApiTestSupport.assertProblemDetails;
import static com.example.aviation.api.AirportApiTestSupport.fixture;
import static com.example.aviation.api.AirportApiTestSupport.json;
import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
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
        airportProviderAnswers("KJFK", json(fixture("kjfk.json")));
        airportProviderAnswers("SBGR", aResponse().withStatus(204));
        assertThat(http.getForEntity("/api/v1/airports/KJFK", String.class).getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<String> response = http.getForEntity("/api/v1/airports/SBGR", String.class);

        Map<String, Object> problem =
                assertProblemDetails(response, HttpStatus.SERVICE_UNAVAILABLE, "/api/v1/airports/SBGR");
        assertThat(problem.get("detail")).isEqualTo("The Airport Provider is unavailable. Try again later.");
        assertThat(response.getHeaders().get("Retry-After"))
                .singleElement()
                .satisfies(retryAfter -> assertThat(Integer.parseInt(retryAfter)).isBetween(1, 3600));
        verify(0, getRequestedFor(urlPathEqualTo("/api/data/airport")).withQueryParam("ids", equalTo("SBGR")));
    }
}
