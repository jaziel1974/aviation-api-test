package com.example.aviation.api;

/** The examples of the OpenAPI description, as the service really answers them. */
final class OpenApiExamples {

    /** KJFK as aviationweather.gov describes it; ObservabilityApiTest compares it with the real response. */
    static final String KJFK = """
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
                { "designator": "04R/22L", "lengthFeet": 8400, "widthFeet": 200, "surface": "ASPHALT" },
                { "designator": "13L/31R", "lengthFeet": 10000, "widthFeet": 150, "surface": "CONCRETE" },
                { "designator": "13R/31L", "lengthFeet": 14511, "widthFeet": 200, "surface": "CONCRETE" }
              ]
            }
            """;

    static final String INVALID_ICAO_CODE = """
            {
              "type": "about:blank",
              "title": "Bad Request",
              "status": 400,
              "detail": "The ICAO Code must be exactly four letters or digits.",
              "instance": "/api/v1/airports/KJF"
            }
            """;

    static final String AIRPORT_NOT_FOUND = """
            {
              "type": "about:blank",
              "title": "Not Found",
              "status": 404,
              "detail": "No Airport was found for ICAO Code ZZZZ.",
              "instance": "/api/v1/airports/ZZZZ"
            }
            """;

    static final String AIRPORT_PROVIDER_BAD_RESPONSE = """
            {
              "type": "about:blank",
              "title": "Bad Gateway",
              "status": 502,
              "detail": "The Airport Provider returned a response that could not be used. Try again later.",
              "instance": "/api/v1/airports/KJFK"
            }
            """;

    static final String AIRPORT_PROVIDER_UNAVAILABLE = """
            {
              "type": "about:blank",
              "title": "Service Unavailable",
              "status": 503,
              "detail": "The Airport Provider is unavailable. Try again later.",
              "instance": "/api/v1/airports/KJFK"
            }
            """;

    static final String AIRPORT_PROVIDER_TIMEOUT = """
            {
              "type": "about:blank",
              "title": "Gateway Timeout",
              "status": 504,
              "detail": "The Airport Provider did not answer in time. Try again later.",
              "instance": "/api/v1/airports/KJFK"
            }
            """;

    private OpenApiExamples() {
    }
}
