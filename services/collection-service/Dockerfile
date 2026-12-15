FROM maven:3.9.11-eclipse-temurin-21-alpine@sha256:922927df2c662cdd47ddb116443d6bec4696cfae3de1a0ddac8fcc7b87ce61ae AS build
WORKDIR /workspace
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw
COPY src/main/ src/main/
RUN ./mvnw -B -DskipTests package

FROM eclipse-temurin:21.0.13.1_2-jre-alpine-3.24@sha256:5d7689f47d670aca766b9503a70bccc2d73b4eb9221ae8f714ae958313c4ce70
USER root
# Apply Alpine security fixes while the pinned Temurin image awaits a rebuild.
RUN apk upgrade --no-cache busybox busybox-binsh ssl_client openssl libssl3 libcrypto3 sqlite-libs libexpat zlib
RUN addgroup -S -g 10001 app && adduser -S -u 10001 -G app app
WORKDIR /app
COPY --from=build --chmod=0444 /workspace/target/collection-service-0.0.1-SNAPSHOT.jar /app/collection-service.jar
USER 10001:10001
EXPOSE 8443
ENTRYPOINT ["java", "-jar", "/app/collection-service.jar"]
