# syntax=docker/dockerfile:1

# ---- Build: compile the Boot jar and split it into layers ----
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace

# Dependencies first, in a layer of their own: CI keeps it between runs, so only a change to the build
# files downloads anything. Maven Central sometimes turns GitHub's servers away for a while, hence the retries.
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
RUN for wait in 15 30 60 120 0; do \
      ./gradlew --no-daemon -q downloadDependencies && exit 0; \
      echo "Could not download the dependencies" >&2; sleep $wait; \
    done; exit 1

# Offline, so a dependency missing from the layer above fails here and not at random later.
COPY src src
RUN ./gradlew --no-daemon --offline -q bootJar \
 && java -Djarmode=tools -jar build/libs/*.jar extract --layers --launcher --destination extracted

# ---- Runtime: JRE only, non-root ----
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

RUN addgroup -S app && adduser -S -G app app

# Least to most frequently changed, so code changes reuse the lower layers.
COPY --from=build /workspace/extracted/dependencies/ ./
COPY --from=build /workspace/extracted/spring-boot-loader/ ./
COPY --from=build /workspace/extracted/snapshot-dependencies/ ./
COPY --from=build /workspace/extracted/application/ ./

USER app
EXPOSE 8080

ENV JAVA_TOOL_OPTIONS="-Xmx256m -XX:+UseSerialGC -XX:+ExitOnOutOfMemoryError"

HEALTHCHECK --interval=15s --timeout=3s --start-period=40s --retries=3 \
  CMD wget -qO- http://127.0.0.1:8080/api/health | grep -q '"UP"' || exit 1

ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
