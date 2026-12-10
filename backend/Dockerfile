# syntax=docker/dockerfile:1

# ---- build -------------------------------------------------------------------
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /src
COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -Pdocker dependency:go-offline
COPY src ./src
# Tests need an embedded PostgreSQL and run in CI (mvn -B clean verify), not in the image build.
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -Pdocker -DskipTests package \
 && java -Djarmode=tools -jar target/dispatch-board-*.jar extract --layers --launcher --destination target/extracted

# ---- runtime -----------------------------------------------------------------
FROM eclipse-temurin:17-jre-jammy
RUN groupadd --system app && useradd --system --gid app --home /app app
WORKDIR /app
COPY --from=build /src/target/extracted/dependencies/ ./
COPY --from=build /src/target/extracted/spring-boot-loader/ ./
COPY --from=build /src/target/extracted/snapshot-dependencies/ ./
COPY --from=build /src/target/extracted/application/ ./
USER app
EXPOSE 8080
# Required at runtime: DB_URL, DB_USERNAME, DB_PASSWORD, JWT_SECRET (base64, >= 256 bit).
# Optional: ALLOWED_ORIGINS, FLYWAY_LOCATIONS, PORT.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
