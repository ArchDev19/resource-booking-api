# syntax=docker/dockerfile:1
# Multi-stage build: the JDK and Maven never reach the runtime image.
# Base images are pinned by digest for reproducible builds; Dependabot proposes updates.

# ---- Build ------------------------------------------------------------------
FROM eclipse-temurin:25-jdk-alpine@sha256:22edbb1021420ae6e248519d1af07577742314d67d4c60fcbb2e285b7e47fa78 AS build
WORKDIR /workspace

# Dependencies first: this layer is cached until pom.xml changes.
COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN --mount=type=cache,target=/root/.m2 ./mvnw --batch-mode --no-transfer-progress dependency:go-offline

COPY src src
# Tests and the format check run in CI before the image is built; here we only package.
RUN --mount=type=cache,target=/root/.m2 \
    ./mvnw --batch-mode --no-transfer-progress package -DskipTests -Dspotless.check.skip=true \
 && java -Djarmode=tools -jar target/resource-booking-api-*.jar extract --layers --launcher --destination extracted

# ---- Runtime ----------------------------------------------------------------
FROM eclipse-temurin:25-jre-alpine@sha256:69c2a26e9894016e274c880fa542956d005b3755f84db765145185e87405bd89

# Unprivileged user with a fixed UID, so orchestrators can enforce runAsNonRoot.
RUN addgroup -S -g 10001 app && adduser -S -D -H -u 10001 -G app app
WORKDIR /app

# Layers ordered from least to most frequently changing, so a code change only ships the last one.
COPY --from=build --chown=app:app /workspace/extracted/dependencies/ ./
COPY --from=build --chown=app:app /workspace/extracted/spring-boot-loader/ ./
COPY --from=build --chown=app:app /workspace/extracted/snapshot-dependencies/ ./
COPY --from=build --chown=app:app /workspace/extracted/application/ ./

USER 10001:10001
EXPOSE 8080

# Size the heap from the container memory limit; crash fast (and get restarted) on OOM
# instead of limping along.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"

HEALTHCHECK --interval=15s --timeout=3s --start-period=40s --retries=3 \
  CMD wget -qO- http://localhost:8080/actuator/health/liveness >/dev/null || exit 1

# Exec form: java is PID 1 and receives SIGTERM directly, so graceful shutdown works.
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
