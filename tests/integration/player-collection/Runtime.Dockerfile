FROM eclipse-temurin:21.0.8_9-jre-alpine@sha256:990397e0495ac088ab6ee3d949a2e97b715a134d8b96c561c5d130b3786a489d
ARG JAR
WORKDIR /app
COPY ${JAR} /app/app.jar
COPY app-entrypoint.sh /app/entrypoint.sh
USER 10001:10001
ENTRYPOINT ["/bin/sh", "/app/entrypoint.sh"]
