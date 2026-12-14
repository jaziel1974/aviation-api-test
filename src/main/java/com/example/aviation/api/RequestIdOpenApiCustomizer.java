package com.example.aviation.api;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.HeaderParameter;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.stereotype.Component;

/** Documents {@link RequestIdFilter}'s {@code X-Request-Id} on every operation, as the filter handles every request. */
@Component
class RequestIdOpenApiCustomizer implements OpenApiCustomizer {

    @Override
    public void customise(OpenAPI openApi) {
        openApi.getPaths().values().forEach(path -> path.readOperations().forEach(operation -> {
            operation.addParametersItem(new HeaderParameter()
                    .name(RequestIdFilter.REQUEST_ID_HEADER)
                    .required(false)
                    .description("Your ID for this request, echoed on the response and carried by every log line"
                            + " written for it. A missing or malformed one is replaced by a generated UUID.")
                    .schema(new StringSchema().pattern(RequestIdFilter.WELL_FORMED_PATTERN).example("my-trace_01")));
            operation.getResponses().values().forEach(response -> response.addHeaderObject(
                    RequestIdFilter.REQUEST_ID_HEADER,
                    new Header()
                            .description("The consumer's X-Request-Id when well formed, a generated UUID otherwise.")
                            .schema(new StringSchema())));
        }));
    }
}
