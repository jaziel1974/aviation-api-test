package com.example.aviation.api;

import static com.example.aviation.api.AirportApiTestSupport.assertProblemDetails;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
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

    @Autowired
    TestRestTemplate http;

    @Autowired
    List<Cache<?, ?>> caches;

    @Autowired
    CircuitBreakerRegistry circuitBreakers;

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
}
