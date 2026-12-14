package com.example.aviation.api;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.wiremock.spring.ConfigureWireMock;
import org.wiremock.spring.EnableWireMock;
import org.wiremock.spring.WireMockConfigurationCustomizer;

/**
 * A test at the HTTP seam: the real service on a random port, the WireMock Airport Provider of the {@code test}
 * profile, and every test starting cold.
 *
 * <p>Every class with this annotation has the same configuration, so they all share one cached Spring context, and so
 * every cache and circuit breaker: {@link StartCold} empties the caches and closes the circuits before each test.
 * WireMock resets itself. Meters are cumulative and never reset: compare counts, never assert an absolute one.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@EnableWireMock(@ConfigureWireMock(configurationCustomizers = AirportApiTest.Http1Only.class))
@ExtendWith(AirportApiTest.StartCold.class)
@interface AirportApiTest {

    /**
     * The JDK HttpClient asks plain-HTTP servers for an HTTP/2 upgrade. WireMock cannot inject connection faults on an
     * HTTP/2 connection and answers 500 instead, so it speaks HTTP/1.1 only.
     */
    class Http1Only implements WireMockConfigurationCustomizer {

        @Override
        public void customize(WireMockConfiguration configuration, ConfigureWireMock options) {
            configuration.http2PlainDisabled(true);
        }
    }

    /** Empties every cache and closes every circuit before each test. */
    class StartCold implements BeforeEachCallback {

        @Override
        public void beforeEach(ExtensionContext context) {
            ApplicationContext spring = SpringExtension.getApplicationContext(context);
            spring.getBeanProvider(Cache.class).forEach(Cache::invalidateAll);
            spring.getBean(CircuitBreakerRegistry.class).getAllCircuitBreakers().forEach(CircuitBreaker::reset);
        }
    }
}
