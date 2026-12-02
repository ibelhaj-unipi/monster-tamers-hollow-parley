FROM maven:3.9.11-eclipse-temurin-21-alpine AS build
WORKDIR /workspace
COPY pom.xml ./
COPY src/ src/
RUN mvn -B -DskipTests package

FROM eclipse-temurin:21.0.13.1_2-jre-alpine-3.24
USER root
RUN apk upgrade --no-cache \
    && addgroup -S -g 10001 app && adduser -S -u 10001 -G app app
WORKDIR /app
COPY --from=build --chown=10001:10001 /workspace/target/gateway-0.0.1-SNAPSHOT.jar /app/gateway.jar
USER 10001:10001
ENTRYPOINT ["java", "-jar", "/app/gateway.jar"]
