# syntax=docker/dockerfile:1

# --- Build: the Maven wrapper on a JDK 21 image ------------------------------------------------------------------------
FROM eclipse-temurin:21-jdk-noble AS build
WORKDIR /workspace

# The wrapper is "only-script": it downloads Maven itself (with curl, present in the image) on the first run.
COPY mvnw ./
COPY .mvn/ .mvn/
COPY pom.xml ./
COPY src/ src/

# The tests run outside the image with ./mvnw verify (WireMock, no Docker needed). The cache mount keeps the Maven
# distribution and the dependencies between builds without putting them in a layer.
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -q package -DskipTests

# Split the Boot jar into layers, from the least to the most often changed, so a code change only rebuilds the last one.
RUN java -Djarmode=tools -jar target/aviation-api-*.jar extract --layers --launcher --destination extracted

# --- Run: a JRE 21 image, as a non-root user ----------------------------------------------------------------------------
FROM eclipse-temurin:21-jre-noble
RUN groupadd --system --gid 10001 app \
    && useradd --system --uid 10001 --gid app --no-create-home --shell /usr/sbin/nologin app
WORKDIR /app

COPY --from=build /workspace/extracted/dependencies/ ./
COPY --from=build /workspace/extracted/spring-boot-loader/ ./
COPY --from=build /workspace/extracted/snapshot-dependencies/ ./
COPY --from=build /workspace/extracted/application/ ./

USER 10001:10001
EXPOSE 8080

# A container-aware heap. Override JAVA_TOOL_OPTIONS to tune the JVM.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"

# Liveness, never /actuator/health: that answers 503 while the circuit breaker is open, and an Airport Provider outage
# must not mark the container unhealthy (ADR-0005).
HEALTHCHECK --interval=10s --timeout=3s --start-period=30s --retries=3 \
    CMD curl -fsS -o /dev/null http://localhost:8080/actuator/health/liveness || exit 1

ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
