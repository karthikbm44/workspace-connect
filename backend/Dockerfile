# Build stage (throwaway): Red Hat UBI9 OpenJDK 21 with Maven
FROM registry.access.redhat.com/ubi9/openjdk-21:latest AS build
USER 0
WORKDIR /build
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B -q -DskipTests package

# Runtime stage: minimal UBI9 OpenJDK 21 runtime, non-root
FROM registry.access.redhat.com/ubi9/openjdk-21-runtime:latest
WORKDIR /app
COPY --from=build --chown=185:0 /build/target/workspace-connect-1.0.0.jar /app/app.jar
COPY --chown=185:0 docker-entrypoint.sh /app/docker-entrypoint.sh
USER 185
ENTRYPOINT ["/bin/sh", "/app/docker-entrypoint.sh"]
