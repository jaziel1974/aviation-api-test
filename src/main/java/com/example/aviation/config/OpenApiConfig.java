package com.example.aviation.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The metadata of the OpenAPI description at /v3/api-docs, shown by the Swagger UI at /swagger-ui.html. */
@Configuration(proxyBeanMethods = false)
class OpenApiConfig {

    @Bean
    OpenAPI openApi(ObjectProvider<BuildProperties> buildProperties) {
        // Build info comes from the Maven build; a run straight from an IDE may have none.
        String version = buildProperties.stream().map(BuildProperties::getVersion).findFirst().orElse("unknown");
        return new OpenAPI().info(new Info()
                .title("Aviation API")
                .version(version)
                .description("""
                        Looks up an Airport by its ICAO Code: its name, IATA Code, Location and Runways, sourced \
                        from an Airport Provider (aviationweather.gov).

                        Airports are cached. When the Airport Provider fails, the last Airport it found is answered \
                        from the last-known-good store, flagged with `X-Data-Stale: true`. Every error is RFC 9457 \
                        Problem Details. Every response echoes the consumer's `X-Request-Id`, or a generated one."""));
    }
}
