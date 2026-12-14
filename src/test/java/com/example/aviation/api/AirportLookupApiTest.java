package com.example.aviation.api;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static com.github.tomakehurst.wiremock.stubbing.Scenario.STARTED;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.tomakehurst.wiremock.client.MappingBuilder;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.github.tomakehurst.wiremock.http.Fault;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.skyscreamer.jsonassert.JSONAssert;
import org.skyscreamer.jsonassert.JSONCompareMode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.wiremock.spring.ConfigureWireMock;
import org.wiremock.spring.EnableWireMock;
import org.wiremock.spring.WireMockConfigurationCustomizer;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@EnableWireMock(@ConfigureWireMock(configurationCustomizers = AirportLookupApiTest.Http1Only.class))
class AirportLookupApiTest {

    /**
     * The JDK HttpClient asks plain-HTTP servers for an HTTP/2 upgrade. WireMock cannot inject connection faults on an
     * HTTP/2 connection and answers 500 instead, so it speaks HTTP/1.1 only.
     */
    public static class Http1Only implements WireMockConfigurationCustomizer {

        @Override
        public void customize(WireMockConfiguration configuration, ConfigureWireMock options) {
            configuration.http2PlainDisabled(true);
        }
    }

    @Autowired
    TestRestTemplate http;

    @Value("${wiremock.server.baseUrl}")
    String wireMockBaseUrl;

    @Autowired
    List<Cache<?, ?>> caches;

    @Autowired
    CircuitBreakerRegistry circuitBreakers;

    /**
     * The Spring context, and so every cache and circuit breaker, is shared by every test: start each one cold, with
     * the circuit closed. WireMock resets itself.
     */
    @BeforeEach
    void startWithEmptyCachesAndClosedCircuits() {
        caches.forEach(Cache::invalidateAll);
        circuitBreakers.getAllCircuitBreakers().forEach(CircuitBreaker::reset);
    }

    @Test
    void returnsTheAirportForAKnownIcaoCode() throws Exception {
        airportProviderAnswers("KJFK", json(fixture("kjfk.json")));

        ResponseEntity<String> response = http.getForEntity("/api/v1/airports/KJFK", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_JSON);
        JSONAssert.assertEquals("""
                {
                  "icaoCode": "KJFK",
                  "iataCode": "JFK",
                  "name": "NEW YORK/JOHN F KENNEDY INTL",
                  "location": {
                    "latitude": 40.6399,
                    "longitude": -73.7787,
                    "elevationMeters": 4,
                    "country": "US",
                    "region": "NY"
                  },
                  "runways": [
                    { "designator": "04L/22R", "lengthFeet": 12079, "widthFeet": 200, "surface": "ASPHALT" },
                    { "designator": "04R/22L", "lengthFeet": 8400,  "widthFeet": 200, "surface": "ASPHALT" },
                    { "designator": "13L/31R", "lengthFeet": 10000, "widthFeet": 150, "surface": "CONCRETE" },
                    { "designator": "13R/31L", "lengthFeet": 14511, "widthFeet": 200, "surface": "CONCRETE" }
                  ]
                }
                """, response.getBody(), JSONCompareMode.STRICT);
    }

    @Test
    void acceptsALowerCaseIcaoCodeAndAnswersInUpperCase() throws Exception {
        airportProviderAnswers("KJFK", json(fixture("kjfk.json")));

        ResponseEntity<String> response = http.getForEntity("/api/v1/airports/kjfk", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JSONAssert.assertEquals("""
                { "icaoCode": "KJFK" }
                """, response.getBody(), JSONCompareMode.LENIENT);
    }

    @Test
    void answersARepeatedLookupFromTheCacheWithoutAskingTheAirportProviderAgain() throws Exception {
        airportProviderAnswers("KJFK", json(fixture("kjfk.json")));

        ResponseEntity<String> first = http.getForEntity("/api/v1/airports/KJFK", String.class);
        ResponseEntity<String> second = http.getForEntity("/api/v1/airports/kjfk", String.class);

        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.OK);
        JSONAssert.assertEquals(first.getBody(), second.getBody(), JSONCompareMode.STRICT);
        verify(1, getRequestedFor(urlPathEqualTo("/api/data/airport")));
    }

    @Test
    void rejectsAnInvalidIcaoCodeWithoutCallingTheAirportProvider() throws Exception {
        ResponseEntity<String> response = http.getForEntity("/api/v1/airports/KJF", String.class);

        Map<String, Object> problem = assertProblemDetails(response, HttpStatus.BAD_REQUEST, "/api/v1/airports/KJF");
        assertThat(problem.get("detail")).isEqualTo("The ICAO Code must be exactly four letters or digits.");
        verify(0, anyRequestedFor(anyUrl()));
    }

    @Test
    void answersNotFoundWhenTheAirportProviderHasNoContent() throws Exception {
        airportProviderAnswers("ZZZZ", aResponse().withStatus(204));

        ResponseEntity<String> response = http.getForEntity("/api/v1/airports/zzzz", String.class);

        Map<String, Object> problem = assertProblemDetails(response, HttpStatus.NOT_FOUND, "/api/v1/airports/zzzz");
        assertThat(problem.get("detail")).isEqualTo("No Airport was found for ICAO Code ZZZZ.");
    }

    @Test
    void answersARepeatedLookupOfAnUnknownIcaoCodeFromTheCacheWithoutAskingTheAirportProviderAgain()
            throws Exception {
        airportProviderAnswers("ZZZZ", aResponse().withStatus(204));

        ResponseEntity<String> first = http.getForEntity("/api/v1/airports/ZZZZ", String.class);
        ResponseEntity<String> second = http.getForEntity("/api/v1/airports/ZZZZ", String.class);

        assertProblemDetails(first, HttpStatus.NOT_FOUND, "/api/v1/airports/ZZZZ");
        assertProblemDetails(second, HttpStatus.NOT_FOUND, "/api/v1/airports/ZZZZ");
        verify(1, getRequestedFor(urlPathEqualTo("/api/data/airport")));
    }

    @Test
    void answersNotFoundWhenTheAirportProviderReturnsAnEmptyArray() throws Exception {
        airportProviderAnswers("ZZZZ", json("[]"));

        ResponseEntity<String> response = http.getForEntity("/api/v1/airports/ZZZZ", String.class);

        Map<String, Object> problem = assertProblemDetails(response, HttpStatus.NOT_FOUND, "/api/v1/airports/ZZZZ");
        assertThat(problem.get("detail")).isEqualTo("No Airport was found for ICAO Code ZZZZ.");
    }

    @Test
    void answersNotFoundWhenNoAirportProviderItemMatchesTheIcaoCode() throws Exception {
        airportProviderAnswers("ZZZZ", json(fixture("kjfk.json")));

        ResponseEntity<String> response = http.getForEntity("/api/v1/airports/ZZZZ", String.class);

        Map<String, Object> problem = assertProblemDetails(response, HttpStatus.NOT_FOUND, "/api/v1/airports/ZZZZ");
        assertThat(problem.get("detail")).isEqualTo("No Airport was found for ICAO Code ZZZZ.");
    }

    @Test
    void answersAnUnknownPathWithProblemDetails() throws Exception {
        ResponseEntity<String> response = http.getForEntity("/api/v1/unknown", String.class);

        assertProblemDetails(response, HttpStatus.NOT_FOUND, "/api/v1/unknown");
    }

    @Test
    void answersAWrongMethodWithProblemDetails() throws Exception {
        ResponseEntity<String> response = http.postForEntity("/api/v1/airports/KJFK", null, String.class);

        assertProblemDetails(response, HttpStatus.METHOD_NOT_ALLOWED, "/api/v1/airports/KJFK");
        verify(0, anyRequestedFor(anyUrl()));
    }

    @Test
    void answersBadGatewayThatHidesTheInternalsWhenTheAirportProviderItemHasNoName() throws Exception {
        airportProviderAnswers("KJFK", json("""
                [ { "icaoId": "KJFK" } ]
                """));

        ResponseEntity<String> response = http.getForEntity("/api/v1/airports/KJFK", String.class);

        Map<String, Object> problem = assertProblemDetails(response, HttpStatus.BAD_GATEWAY, "/api/v1/airports/KJFK");
        assertThat(problem.get("detail"))
                .isEqualTo("The Airport Provider returned a response that could not be used. Try again later.");
        assertThat(response.getBody())
                .doesNotContainIgnoringCase("exception")
                .doesNotContainIgnoringCase("without name")
                .doesNotContainIgnoringCase("trace")
                .doesNotContainIgnoringCase("aviationweather")
                .doesNotContain(wireMockBaseUrl);
    }

    @Test
    void answersBadGatewayWithoutRetryingWhenTheAirportProviderPayloadIsUnreadable() throws Exception {
        airportProviderAnswers("KJFK", json("[ { \"icaoId\": \"KJFK\", "));

        ResponseEntity<String> response = http.getForEntity("/api/v1/airports/KJFK", String.class);

        assertProblemDetails(response, HttpStatus.BAD_GATEWAY, "/api/v1/airports/KJFK");
        assertThat(response.getBody()).doesNotContainIgnoringCase("json").doesNotContainIgnoringCase("exception");
        verify(1, getRequestedFor(urlPathEqualTo("/api/data/airport")));
    }

    @Test
    void answersBadGatewayWhenAnAirportProviderItemHasNoIcaoCode() throws Exception {
        airportProviderAnswers("KJFK", json("""
                [ { "name": "NEW YORK/JOHN F KENNEDY INTL" } ]
                """));

        ResponseEntity<String> response = http.getForEntity("/api/v1/airports/KJFK", String.class);

        assertProblemDetails(response, HttpStatus.BAD_GATEWAY, "/api/v1/airports/KJFK");
    }

    @Test
    void retriesTransientAirportProviderFailuresInvisiblyToTheConsumer() throws Exception {
        stubFor(airportLookup("KJFK").inScenario("transient failure").whenScenarioStateIs(STARTED)
                .willReturn(aResponse().withStatus(500)).willSetStateTo("failed once"));
        stubFor(airportLookup("KJFK").inScenario("transient failure").whenScenarioStateIs("failed once")
                .willReturn(aResponse().withStatus(503)).willSetStateTo("failed twice"));
        stubFor(airportLookup("KJFK").inScenario("transient failure").whenScenarioStateIs("failed twice")
                .willReturn(json(fixture("kjfk.json"))));

        ResponseEntity<String> response = http.getForEntity("/api/v1/airports/KJFK", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JSONAssert.assertEquals("""
                { "icaoCode": "KJFK", "name": "NEW YORK/JOHN F KENNEDY INTL" }
                """, response.getBody(), JSONCompareMode.LENIENT);
        verify(3, getRequestedFor(urlPathEqualTo("/api/data/airport")));
    }

    /** The test profile's read timeout is far below the Airport Provider's delay. */
    @Test
    void answersGatewayTimeoutAfterThreeAttemptsWhenTheAirportProviderIsTooSlow() throws Exception {
        airportProviderAnswers("KJFK", json(fixture("kjfk.json")).withFixedDelay(1_000));

        ResponseEntity<String> response = http.getForEntity("/api/v1/airports/KJFK", String.class);

        Map<String, Object> problem =
                assertProblemDetails(response, HttpStatus.GATEWAY_TIMEOUT, "/api/v1/airports/KJFK");
        assertThat(problem.get("detail")).isEqualTo("The Airport Provider did not answer in time. Try again later.");
        assertThat(response.getBody()).doesNotContainIgnoringCase("timed out").doesNotContain(wireMockBaseUrl);
        verify(3, getRequestedFor(urlPathEqualTo("/api/data/airport")));
    }

    /**
     * Garbage instead of an HTTP response, then a closed connection. Not a plain connection reset: the JDK HttpClient
     * re-sends a GET by itself once when a connection drops before any response byte, which would double the count.
     */
    @Test
    void answersBadGatewayAfterThreeAttemptsWhenTheAirportProviderConnectionKeepsFailing() throws Exception {
        airportProviderAnswers("KJFK", aResponse().withFault(Fault.RANDOM_DATA_THEN_CLOSE));

        ResponseEntity<String> response = http.getForEntity("/api/v1/airports/KJFK", String.class);

        assertProblemDetails(response, HttpStatus.BAD_GATEWAY, "/api/v1/airports/KJFK");
        assertThat(response.getBody()).doesNotContainIgnoringCase("exception").doesNotContain(wireMockBaseUrl);
        verify(3, getRequestedFor(urlPathEqualTo("/api/data/airport")));
    }

    @Test
    void passesOnTheAirportProvidersRetryAfterWithoutRetryingWhenItsQuotaIsExhausted() throws Exception {
        airportProviderAnswers("KJFK", aResponse().withStatus(429).withHeader("Retry-After", "30"));

        ResponseEntity<String> response = http.getForEntity("/api/v1/airports/KJFK", String.class);

        Map<String, Object> problem =
                assertProblemDetails(response, HttpStatus.SERVICE_UNAVAILABLE, "/api/v1/airports/KJFK");
        assertThat(problem.get("detail")).isEqualTo("The Airport Provider is unavailable. Try again later.");
        assertThat(response.getHeaders().get("Retry-After")).containsExactly("30");
        verify(1, getRequestedFor(urlPathEqualTo("/api/data/airport")));
    }

    @Test
    void sendsNoRetryAfterWhenTheAirportProviderGaveNoneWithItsExhaustedQuota() throws Exception {
        airportProviderAnswers("KJFK", aResponse().withStatus(429));

        ResponseEntity<String> response = http.getForEntity("/api/v1/airports/KJFK", String.class);

        assertProblemDetails(response, HttpStatus.SERVICE_UNAVAILABLE, "/api/v1/airports/KJFK");
        assertThat(response.getHeaders().containsKey("Retry-After")).isFalse();
        verify(1, getRequestedFor(urlPathEqualTo("/api/data/airport")));
    }

    /**
     * The test profile opens the circuit after 4 calls, all failed, and keeps it open for 10 s: the first lookup fails
     * 3 times, the second fails once more and opens it.
     */
    @Test
    void stopsAskingTheFailingAirportProviderAndSaysWhenToRetry() throws Exception {
        airportProviderAnswers("KJFK", aResponse().withStatus(503));
        airportProviderAnswers("SBGR", aResponse().withStatus(204));
        http.getForEntity("/api/v1/airports/KJFK", String.class);
        http.getForEntity("/api/v1/airports/KJFK", String.class);

        ResponseEntity<String> response = http.getForEntity("/api/v1/airports/SBGR", String.class);

        Map<String, Object> problem =
                assertProblemDetails(response, HttpStatus.SERVICE_UNAVAILABLE, "/api/v1/airports/SBGR");
        assertThat(problem.get("detail")).isEqualTo("The Airport Provider is unavailable. Try again later.");
        assertThat(response.getHeaders().get("Retry-After"))
                .singleElement()
                .satisfies(retryAfter -> assertThat(Integer.parseInt(retryAfter)).isBetween(1, 10));
        verify(0, getRequestedFor(urlPathEqualTo("/api/data/airport")).withQueryParam("ids", equalTo("SBGR")));
    }

    /** A 429 is never retried, so 4 lookups are the 4 failed calls that open the circuit in the test profile. */
    @Test
    void stopsAskingTheAirportProviderOnceItKeepsReportingItsQuotaExhausted() throws Exception {
        airportProviderAnswers("KJFK", aResponse().withStatus(429));
        for (int lookup = 0; lookup < 4; lookup++) {
            http.getForEntity("/api/v1/airports/KJFK", String.class);
        }

        ResponseEntity<String> response = http.getForEntity("/api/v1/airports/KJFK", String.class);

        assertProblemDetails(response, HttpStatus.SERVICE_UNAVAILABLE, "/api/v1/airports/KJFK");
        assertThat(response.getHeaders().containsKey("Retry-After")).isTrue();
        verify(4, getRequestedFor(urlPathEqualTo("/api/data/airport")));
    }

    /** The headers come at once, but the body takes far longer than the test profile's read timeout. */
    @Test
    void answersGatewayTimeoutAfterThreeAttemptsWhenTheAirportProviderKeepsStallingItsAnswer() throws Exception {
        airportProviderAnswers("KJFK", json(fixture("kjfk.json")).withChunkedDribbleDelay(5, 1_500));

        ResponseEntity<String> response = http.getForEntity("/api/v1/airports/KJFK", String.class);

        assertProblemDetails(response, HttpStatus.GATEWAY_TIMEOUT, "/api/v1/airports/KJFK");
        verify(3, getRequestedFor(urlPathEqualTo("/api/data/airport")));
    }

    /** The headers say 200, then the body breaks off: an I/O error, retried like any other. */
    @Test
    void answersBadGatewayAfterThreeAttemptsWhenTheAirportProviderKeepsBreakingOffItsAnswer() throws Exception {
        airportProviderAnswers("KJFK", aResponse().withFault(Fault.MALFORMED_RESPONSE_CHUNK));

        ResponseEntity<String> response = http.getForEntity("/api/v1/airports/KJFK", String.class);

        assertProblemDetails(response, HttpStatus.BAD_GATEWAY, "/api/v1/airports/KJFK");
        verify(3, getRequestedFor(urlPathEqualTo("/api/data/airport")));
    }

    @Test
    void answersBadGatewayAfterThreeAttemptsWhenTheAirportProviderKeepsFailing() throws Exception {
        airportProviderAnswers("KJFK", aResponse().withStatus(503).withBody("aviationweather is down"));

        ResponseEntity<String> response = http.getForEntity("/api/v1/airports/KJFK", String.class);

        assertProblemDetails(response, HttpStatus.BAD_GATEWAY, "/api/v1/airports/KJFK");
        assertThat(response.getBody()).doesNotContainIgnoringCase("aviationweather");
        verify(3, getRequestedFor(urlPathEqualTo("/api/data/airport")));
    }

    /**
     * Asserts the response is RFC 9457 Problem Details with exactly the agreed members, and nothing else.
     *
     * @return the body, for assertions on {@code detail}
     */
    private static Map<String, Object> assertProblemDetails(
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
    private static void airportProviderAnswers(String icaoCode, ResponseDefinitionBuilder response) {
        stubFor(airportLookup(icaoCode).willReturn(response));
    }

    /** The Airport Provider request that looks up {@code icaoCode}. */
    private static MappingBuilder airportLookup(String icaoCode) {
        return get(urlPathEqualTo("/api/data/airport"))
                .withQueryParam("ids", equalTo(icaoCode))
                .withQueryParam("format", equalTo("json"));
    }

    private static ResponseDefinitionBuilder json(String body) {
        return aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody(body);
    }

    private static String fixture(String name) throws IOException {
        try (InputStream in = AirportLookupApiTest.class.getResourceAsStream("/provider/aviationweather/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
