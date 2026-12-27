# syntax=docker/dockerfile:1

FROM maven:3.9.12-eclipse-temurin-21 AS build
WORKDIR /workspace
ENV MAVEN_OPTS="-Xmx384m"

COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -B -Dmaven.artifact.threads=2 -DincludeScope=runtime dependency:resolve

COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -B -Dmaven.artifact.threads=2 -Dmaven.test.skip=true package \
    && find target -maxdepth 1 -name '*.jar' ! -name '*plain*' ! -name '*sources*' -exec cp {} /workspace/app.jar \;

FROM eclipse-temurin:21-jre-jammy AS runtime
RUN groupadd -r appgroup \
    && useradd -r -g appgroup appuser

WORKDIR /app
COPY --from=build /workspace/app.jar app.jar
USER appuser

EXPOSE 8080

HEALTHCHECK --interval=15s --timeout=5s --start-period=45s --retries=5 \
  CMD curl -fsS http://127.0.0.1:8080/actuator/health/readiness || curl -fsS http://127.0.0.1:8080/actuator/health || exit 1

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
