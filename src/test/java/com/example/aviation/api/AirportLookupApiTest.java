package com.example.aviation.api;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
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
import org.wiremock.spring.EnableWireMock;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@EnableWireMock
class AirportLookupApiTest {

    @Autowired
    TestRestTemplate http;

    @Value("${wiremock.server.baseUrl}")
    String wireMockBaseUrl;

    @Test
    void returnsTheAirportForAKnownIcaoCode() throws Exception {
        stubFor(get(urlPathEqualTo("/api/data/airport"))
                .withQueryParam("ids", equalTo("KJFK"))
                .withQueryParam("format", equalTo("json"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody(fixture("kjfk.json"))));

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
        stubFor(get(urlPathEqualTo("/api/data/airport"))
                .withQueryParam("ids", equalTo("KJFK"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody(fixture("kjfk.json"))));

        ResponseEntity<String> response = http.getForEntity("/api/v1/airports/kjfk", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JSONAssert.assertEquals("""
                { "icaoCode": "KJFK" }
                """, response.getBody(), JSONCompareMode.LENIENT);
    }

    @Test
    void rejectsAnInvalidIcaoCodeWithoutCallingTheAirportProvider() throws Exception {
        ResponseEntity<String> response = http.getForEntity("/api/v1/airports/KJF", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        JSONAssert.assertEquals("""
                {
                  "type": "about:blank",
                  "title": "Bad Request",
                  "status": 400,
                  "detail": "The ICAO Code must be exactly four letters or digits.",
                  "instance": "/api/v1/airports/KJF"
                }
                """, response.getBody(), JSONCompareMode.STRICT);
        verify(0, anyRequestedFor(anyUrl()));
    }

    @Test
    void answersNotFoundWhenTheAirportProviderHasNoContent() throws Exception {
        stubFor(get(urlPathEqualTo("/api/data/airport"))
                .withQueryParam("ids", equalTo("ZZZZ"))
                .willReturn(aResponse().withStatus(204)));

        ResponseEntity<String> response = http.getForEntity("/api/v1/airports/zzzz", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        JSONAssert.assertEquals("""
                {
                  "type": "about:blank",
                  "title": "Not Found",
                  "status": 404,
                  "detail": "No Airport was found for ICAO Code ZZZZ.",
                  "instance": "/api/v1/airports/zzzz"
                }
                """, response.getBody(), JSONCompareMode.STRICT);
    }

    @Test
    void answersNotFoundWhenTheAirportProviderReturnsAnEmptyArray() {
        stubFor(get(urlPathEqualTo("/api/data/airport"))
                .withQueryParam("ids", equalTo("ZZZZ"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("[]")));

        ResponseEntity<String> response = http.getForEntity("/api/v1/airports/ZZZZ", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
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
    void answersAnUnexpectedFailureWithProblemDetailsThatHideTheInternals() throws Exception {
        stubFor(get(urlPathEqualTo("/api/data/airport"))
                .withQueryParam("ids", equalTo("KJFK"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                                [ { "icaoId": "KJFK" } ]
                                """)));

        ResponseEntity<String> response = http.getForEntity("/api/v1/airports/KJFK", String.class);

        assertThat(response.getStatusCode().is5xxServerError()).isTrue();
        assertProblemDetails(response, HttpStatus.valueOf(response.getStatusCode().value()), "/api/v1/airports/KJFK");
        assertThat(response.getBody())
                .doesNotContainIgnoringCase("exception")
                .doesNotContainIgnoringCase("without name")
                .doesNotContainIgnoringCase("trace")
                .doesNotContainIgnoringCase("aviationweather")
                .doesNotContain(wireMockBaseUrl);
    }

    /** The response is RFC 9457 Problem Details with exactly the agreed members, and nothing else. */
    private static void assertProblemDetails(ResponseEntity<String> response, HttpStatus status, String instance)
            throws Exception {
        assertThat(response.getStatusCode()).isEqualTo(status);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        Map<String, Object> body = new ObjectMapper().readValue(response.getBody(), new TypeReference<>() {});
        assertThat(body).containsOnlyKeys("type", "title", "status", "detail", "instance");
        assertThat(body.get("type")).isEqualTo("about:blank");
        assertThat(body.get("title")).isEqualTo(status.getReasonPhrase());
        assertThat(body.get("status")).isEqualTo(status.value());
        assertThat((String) body.get("detail")).isNotBlank();
        assertThat(body.get("instance")).isEqualTo(instance);
    }

    private static String fixture(String name) throws IOException {
        try (InputStream in = AirportLookupApiTest.class.getResourceAsStream("/provider/aviationweather/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
