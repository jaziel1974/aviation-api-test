package com.example.aviation.api;

import static com.example.aviation.api.AirportApiTestSupport.airportProviderAnswers;
import static com.example.aviation.api.AirportApiTestSupport.assertProblemDetails;
import static com.example.aviation.api.AirportApiTestSupport.fixture;
import static com.example.aviation.api.AirportApiTestSupport.json;
import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static org.assertj.core.api.Assertions.assertThat;

import com.example.aviation.domain.Airport;
import com.example.aviation.domain.IcaoCode;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.skyscreamer.jsonassert.JSONAssert;
import org.skyscreamer.jsonassert.JSONCompareMode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.wiremock.spring.ConfigureWireMock;
import org.wiremock.spring.EnableWireMock;

/**
 * What operators and API consumers see beside the lookup itself: the actuator, the metrics and the API description.
 * Configured exactly like {@link AirportLookupApiTest}, so both share one cached Spring context.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@EnableWireMock(@ConfigureWireMock(configurationCustomizers = AirportLookupApiTest.Http1Only.class))
class ObservabilityApiTest {

    private static final String REQUEST_ID = "X-Request-Id";

    @Autowired
    TestRestTemplate http;

    @Autowired
    List<Cache<?, ?>> caches;

    @Autowired
    CircuitBreakerRegistry circuitBreakers;

    /** The primary cache: emptied by a test to make an Airport's fresh entry expire before its TTL. */
    @Autowired
    Cache<IcaoCode, Optional<Airport>> airportCache;

    /** The context is shared: start each test cold, with the circuit closed. Meters are cumulative and never reset. */
    @BeforeEach
    void startWithEmptyCachesAndClosedCircuits() {
        caches.forEach(Cache::invalidateAll);
        circuitBreakers.getAllCircuitBreakers().forEach(CircuitBreaker::reset);
    }

    @Test
    void exposesPrometheusMetrics() {
        ResponseEntity<String> response = http.getForEntity("/actuator/prometheus", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getContentType().isCompatibleWith(MediaType.TEXT_PLAIN)).isTrue();
        assertThat(response.getBody()).contains("# TYPE ");
    }

    @Test
    void tellsWhichBuildIsRunning() throws Exception {
        ResponseEntity<String> response = http.getForEntity("/actuator/info", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode build = new ObjectMapper().readTree(response.getBody()).path("build");
        assertThat(build.path("artifact").asText()).isEqualTo("aviation-api");
        assertThat(build.path("version").asText()).isNotBlank();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/actuator", "/actuator/env", "/actuator/beans", "/actuator/configprops", "/actuator/heapdump"})
    void hidesEveryOtherActuatorEndpoint(String path) throws Exception {
        ResponseEntity<String> response = http.getForEntity(path, String.class);

        assertProblemDetails(response, HttpStatus.NOT_FOUND, path);
    }

    /** ADR-0005: an Airport Provider outage must never pull the instance out of the load balancer. */
    @ParameterizedTest
    @ValueSource(strings = {"/actuator/health/liveness", "/actuator/health/readiness"})
    void keepsTheProbeUpWhileTheCircuitIsOpen(String probe) throws Exception {
        openTheCircuit();

        ResponseEntity<String> response = http.getForEntity(probe, String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(new ObjectMapper().readTree(response.getBody()).path("status").asText()).isEqualTo("UP");
    }

    /** A miss asks the Airport Provider through retry, circuit breaker and rate limiter; the repeat is a cache hit. */
    @Test
    void measuresEveryStepOfALookup() throws Exception {
        airportProviderAnswers("KJFK", json(fixture("kjfk.json")));
        String before = scrape();

        http.getForEntity("/api/v1/airports/KJFK", String.class);
        http.getForEntity("/api/v1/airports/KJFK", String.class);

        String after = scrape();
        assertIncrease(before, after, 2, "http_server_requests_seconds_count{error=\"none\",exception=\"none\","
                + "method=\"GET\",outcome=\"SUCCESS\",status=\"200\",uri=\"/api/v1/airports/{icaoCode}\"}");
        assertIncrease(before, after, 1, "cache_gets_total{cache=\"airports\",result=\"miss\"}");
        assertIncrease(before, after, 1, "cache_gets_total{cache=\"airports\",result=\"hit\"}");
        assertIncrease(before, after, 1,
                "resilience4j_retry_calls_total{kind=\"successful_without_retry\",name=\"aviationweather\"}");
        assertIncrease(before, after, 1,
                "resilience4j_circuitbreaker_calls_seconds_count{kind=\"successful\",name=\"aviationweather\"}");
        assertThat(after).containsPattern("(?m)^resilience4j_ratelimiter_available_permissions\\{name=\"aviationweather\"\\} ");
        assertThat(after).containsPattern("(?m)^cache_size\\{cache=\"airports-last-known-good\"\\} ");
    }

    /** ADR-0004: operators can alert on prolonged degradation. */
    @Test
    void countsEveryAirportServedStale() throws Exception {
        airportProviderAnswers("KJFK", json(fixture("kjfk.json")));
        http.getForEntity("/api/v1/airports/KJFK", String.class);
        airportCache.invalidate(new IcaoCode("KJFK"));
        airportProviderAnswers("KJFK", aResponse().withStatus(503));
        String before = scrape();

        ResponseEntity<String> stale = http.getForEntity("/api/v1/airports/KJFK", String.class);

        assertThat(stale.getHeaders().get("X-Data-Stale")).containsExactly("true");
        String after = scrape();
        assertIncrease(before, after, 1, "airports_served_stale_total");
        assertIncrease(before, after, 1, "cache_gets_total{cache=\"airports-last-known-good\",result=\"hit\"}");
    }

    /** Operators see Airport Provider trouble at a glance, while the probes above stay UP. */
    @Test
    void reportsTheOpenCircuitAsDownInTheOverallHealth() throws Exception {
        openTheCircuit();

        ResponseEntity<String> response = http.getForEntity("/actuator/health", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        JsonNode health = new ObjectMapper().readTree(response.getBody());
        assertThat(health.path("status").asText()).isEqualTo("DOWN");
        JsonNode circuit = health.at("/components/circuitBreakers/details/aviationweather");
        assertThat(circuit.path("status").asText()).isEqualTo("DOWN");
        assertThat(circuit.at("/details/state").asText()).isEqualTo("OPEN");
    }

    @ParameterizedTest
    @MethodSource("wellFormedRequestIds")
    void echoesTheRequestIdTheConsumerSent(String requestId) throws Exception {
        airportProviderAnswers("KJFK", json(fixture("kjfk.json")));

        ResponseEntity<String> response = getWithRequestId("/api/v1/airports/KJFK", requestId);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().get(REQUEST_ID)).containsExactly(requestId);
    }

    static List<String> wellFormedRequestIds() {
        return List.of("my-trace_01.A", "0b6f2a0e-5c1d-4f7e-9a3b-2d8c4e6f1a7b", "a".repeat(64));
    }

    @Test
    void generatesARequestIdWhenTheConsumerSentNone() throws Exception {
        airportProviderAnswers("KJFK", json(fixture("kjfk.json")));

        ResponseEntity<String> response = http.getForEntity("/api/v1/airports/KJFK", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().get(REQUEST_ID)).singleElement().satisfies(this::assertUuid);
    }

    @ParameterizedTest
    @CsvSource({
        "/api/v1/airports/KJF,  400",
        "/api/v1/unknown,       404",
        "/api/v1/airports/KJFK, 502"
    })
    void echoesTheRequestIdOnErrorsToo(String path, int status) throws Exception {
        airportProviderAnswers("KJFK", aResponse().withStatus(503));

        ResponseEntity<String> response = getWithRequestId(path, "my-trace_01.A");

        assertThat(response.getStatusCode().value()).isEqualTo(status);
        assertThat(response.getHeaders().get(REQUEST_ID)).containsExactly("my-trace_01.A");
    }

    /**
     * Only {@code [A-Za-z0-9._-]{1,64}} is reused: anything else could forge or break a log line. Raw CR/LF never
     * reaches the service, as it ends the header line.
     */
    @ParameterizedTest
    @MethodSource("malformedRequestIds")
    void replacesAMalformedRequestIdWithAGeneratedOne(String malformed) throws Exception {
        airportProviderAnswers("KJFK", json(fixture("kjfk.json")));

        ResponseEntity<String> response = getWithRequestId("/api/v1/airports/KJFK", malformed);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().get(REQUEST_ID)).singleElement().satisfies(this::assertUuid);
    }

    static List<String> malformedRequestIds() {
        return List.of(
                "",
                "two words",
                "tab\tseparated",
                "%0d%0a2026-12-14 INFO forged log line",
                "<script>alert(1)</script>",
                "{\"json\":\"injection\"}",
                "../../etc/passwd",
                "café",
                "a".repeat(65),
                "a".repeat(5_000));
    }

    private void assertUuid(String requestId) {
        assertThat(requestId).matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    }

    @Test
    void servesTheSwaggerUi() {
        ResponseEntity<String> response = http.getForEntity("/swagger-ui.html", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getContentType().isCompatibleWith(MediaType.TEXT_HTML)).isTrue();
        assertThat(response.getBody()).contains("Swagger UI");
    }

    /** The example is compared with what the service really answers, so the two never drift apart. */
    @Test
    void documentsTheAirportLookupWithARealExample() throws Exception {
        airportProviderAnswers("KJFK", json(fixture("kjfk.json")));
        String real = http.getForEntity("/api/v1/airports/KJFK", String.class).getBody();

        JsonNode ok = airportLookupDocs().at("/responses/200");

        JsonNode example = ok.at("/content/application~1json/examples/KJFK/value");
        assertThat(example.isMissingNode()).as("the KJFK example is documented").isFalse();
        JSONAssert.assertEquals(real, example.toString(), JSONCompareMode.STRICT);
        assertThat(ok.at("/headers/X-Data-Stale/description").asText()).contains("last-known-good store");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "400 | Bad Request           | The ICAO Code must be exactly four letters or digits.",
        "404 | Not Found             | No Airport was found for ICAO Code ZZZZ.",
        "502 | Bad Gateway           | The Airport Provider returned a response that could not be used. Try again later.",
        "503 | Service Unavailable   | The Airport Provider is unavailable. Try again later.",
        "504 | Gateway Timeout       | The Airport Provider did not answer in time. Try again later."
    })
    void documentsEachErrorWithAProblemDetailsExample(int status, String title, String detail) throws Exception {
        JsonNode error = airportLookupDocs().at("/responses/" + status);

        JsonNode examples = error.at("/content/application~1problem+json/examples");
        assertThat(examples.size()).as("examples of the %s", status).isEqualTo(1);
        JsonNode example = examples.elements().next().path("value");
        assertThat(example.path("type").asText()).isEqualTo("about:blank");
        assertThat(example.path("title").asText()).isEqualTo(title);
        assertThat(example.path("status").asInt()).isEqualTo(status);
        assertThat(example.path("detail").asText()).isEqualTo(detail);
        assertThat(example.path("instance").asText()).startsWith("/api/v1/airports/");
    }

    @Test
    void documentsWhenToRetryAfterTheAirportProviderIsUnavailable() throws Exception {
        JsonNode unavailable = airportLookupDocs().at("/responses/503");

        assertThat(unavailable.at("/headers/Retry-After/description").asText()).isNotBlank();
        assertThat(unavailable.at("/headers/Retry-After/schema/type").asText()).isEqualTo("integer");
    }

    @Test
    void describesTheApiOfTheRunningBuild() throws Exception {
        JsonNode build = new ObjectMapper().readTree(http.getForObject("/actuator/info", String.class)).path("build");

        JsonNode info = new ObjectMapper().readTree(http.getForObject("/v3/api-docs", String.class)).path("info");

        assertThat(info.path("title").asText()).isEqualTo("Aviation API");
        assertThat(info.path("version").asText()).isEqualTo(build.path("version").asText());
        assertThat(info.path("description").asText()).contains("Airport Provider");
    }

    @Test
    void documentsTheIcaoCodeParameter() throws Exception {
        JsonNode lookup = airportLookupDocs();

        assertThat(lookup.path("parameters"))
                .filteredOn(parameter -> parameter.path("name").asText().equals("icaoCode"))
                .singleElement()
                .satisfies(parameter -> {
                    assertThat(parameter.path("in").asText()).isEqualTo("path");
                    assertThat(parameter.path("description").asText()).contains("four letters or digits");
                    assertThat(parameter.path("example").asText()).isEqualTo("KJFK");
                });
    }

    @Test
    void documentsTheRequestIdOnTheRequestAndOnEveryResponse() throws Exception {
        JsonNode lookup = airportLookupDocs();

        assertThat(lookup.path("parameters"))
                .filteredOn(parameter -> parameter.path("name").asText().equals(REQUEST_ID))
                .singleElement()
                .satisfies(parameter -> {
                    assertThat(parameter.path("in").asText()).isEqualTo("header");
                    assertThat(parameter.path("required").asBoolean()).isFalse();
                    assertThat(parameter.at("/schema/pattern").asText()).isEqualTo("^[A-Za-z0-9._-]{1,64}$");
                });
        assertThat(lookup.path("responses").properties())
                .extracting(Map.Entry::getKey)
                .containsExactlyInAnyOrder("200", "400", "404", "502", "503", "504");
        assertThat(lookup.path("responses").properties()).allSatisfy(response ->
                assertThat(response.getValue().at("/headers/" + REQUEST_ID + "/description").asText())
                        .as("X-Request-Id on the %s", response.getKey())
                        .isNotBlank());
    }

    /** The OpenAPI description of {@code GET /api/v1/airports/{icaoCode}}. */
    private JsonNode airportLookupDocs() throws Exception {
        ResponseEntity<String> response = http.getForEntity("/v3/api-docs", String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode operation = new ObjectMapper().readTree(response.getBody()).at("/paths/~1api~1v1~1airports~1{icaoCode}/get");
        assertThat(operation.isMissingNode()).as("GET /api/v1/airports/{icaoCode} is documented").isFalse();
        return operation;
    }

    private ResponseEntity<String> getWithRequestId(String path, String requestId) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(REQUEST_ID, requestId);
        return http.exchange(path, HttpMethod.GET, new HttpEntity<>(headers), String.class);
    }

    private String scrape() {
        ResponseEntity<String> response = http.getForEntity("/actuator/prometheus", String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    /** Meters are cumulative across the shared context: compare two scrapes, never an absolute count. */
    private static void assertIncrease(String before, String after, double increase, String series) {
        assertThat(after).as("series %s", series).containsPattern("(?m)^" + Pattern.quote(series) + " ");
        assertThat(sample(after, series) - sample(before, series)).as("increase of %s", series).isEqualTo(increase);
    }

    /** The series' value, or 0 before its first sample. */
    private static double sample(String scrape, String series) {
        return scrape.lines()
                .filter(line -> line.startsWith(series + " "))
                .mapToDouble(line -> Double.parseDouble(line.substring(series.length() + 1).trim()))
                .findFirst()
                .orElse(0);
    }

    /**
     * The test profile opens the circuit after 4 calls, all failed: the first lookup fails 3 times, the second once
     * more. The third is refused without asking the Airport Provider.
     */
    private void openTheCircuit() {
        airportProviderAnswers("KJFK", aResponse().withStatus(503));
        http.getForEntity("/api/v1/airports/KJFK", String.class);
        http.getForEntity("/api/v1/airports/KJFK", String.class);
        assertThat(http.getForEntity("/api/v1/airports/KJFK", String.class).getStatusCode())
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }
}
