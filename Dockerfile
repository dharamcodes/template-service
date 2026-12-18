# syntax=docker/dockerfile:1.7

FROM gradle:jdk27 AS builder
WORKDIR /app
COPY --chown=gradle:gradle gradlew settings.gradle build.gradle gradle.properties ./
COPY --chown=gradle:gradle gradle ./gradle
RUN chmod +x ./gradlew && ./gradlew dependencies --no-daemon
COPY --chown=gradle:gradle src ./src
RUN ./gradlew bootJar -x test --no-daemon && \
    rm -f /app/build/libs/*-plain.jar && \
    cp /app/build/libs/template-service-*.jar /app/app.jar

FROM amazoncorretto:27-al2023-headless
ARG APP_VERSION=dev
ARG GIT_SHA=unknown

LABEL org.opencontainers.image.title="template-service" \
      org.opencontainers.image.version="${APP_VERSION}" \
      org.opencontainers.image.revision="${GIT_SHA}"

WORKDIR /app
COPY --from=builder --chmod=444 /app/app.jar /app/app.jar

ENV APP_VERSION="${APP_VERSION}" \
    SPRING_PROFILES_ACTIVE="prod" \
    JDK_JAVA_OPTIONS="-XX:MaxRAMPercentage=75.0 -XX:+UseG1GC -XX:+ExitOnOutOfMemoryError --sun-misc-unsafe-memory-access=allow -Djava.security.egd=file:/dev/./urandom"

USER 10001:10001
EXPOSE 8081 8082

HEALTHCHECK --interval=15s --timeout=5s --start-period=25s --retries=4 \
  CMD bash -c 'PORT="${MANAGEMENT_SERVER_PORT:-8082}"; exec 3<>/dev/tcp/127.0.0.1/"${PORT}" && printf "GET /actuator/health HTTP/1.0\r\nHost: localhost\r\n\r\n" >&3 && grep -q "\"status\":\"UP\"" <&3' || exit 1

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
