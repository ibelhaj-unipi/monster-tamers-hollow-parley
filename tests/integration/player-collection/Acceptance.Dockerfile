FROM maven:3.9.11-eclipse-temurin-21-alpine@sha256:922927df2c662cdd47ddb116443d6bec4696cfae3de1a0ddac8fcc7b87ce61ae AS java

FROM postgres:16.10-alpine3.22@sha256:029660641a0cfc575b14f336ba448fb8a75fd595d42e1fa316b9fb4378742297
RUN apk add --no-cache libstdc++
COPY --from=java /opt/java/openjdk /opt/java/openjdk
COPY --from=java /usr/share/maven /usr/share/maven
ENV JAVA_HOME=/opt/java/openjdk HOME=/work
ENV PATH="/opt/java/openjdk/bin:/usr/share/maven/bin:${PATH}"
WORKDIR /work
RUN chown postgres:postgres /work
ARG PLAYER_SOURCE_SHA256
ARG COLLECTION_SOURCE_SHA256
COPY --chown=postgres:postgres player.tar collection.tar /work/
USER postgres
RUN printf '%s  %s\n' "$PLAYER_SOURCE_SHA256" player.tar "$COLLECTION_SOURCE_SHA256" collection.tar | sha256sum -c - && \
    tar -xf player.tar && tar -xf collection.tar && rm player.tar collection.tar
COPY --chown=postgres:postgres fixtures/ /work/services/player-service/src/test/java/it/unipi/monstertamers/playerservice/
COPY run-in-container.sh /usr/local/bin/run-collection-acceptance
# Resolve the Surefire provider during the build. The acceptance suite is disabled
# until execution in the network-disabled container.
RUN mvn -B -ntp -f services/collection-service/pom.xml -DskipTests package && \
    mvn -B -ntp -f services/player-service/pom.xml -Dtest=CollectionProviderContractTests -Dcollection.provider.contract=false test && \
    rm -rf services/player-service/target/surefire-reports && \
    cd services/player-service/target/classes && \
    find . -type f -print0 | sort -z | xargs -0 sha256sum | sha256sum > /work/player-classes.sha256

ARG PLAYER_SHA
ARG COLLECTION_SHA
LABEL org.monstertamers.player.sha="${PLAYER_SHA}" \
      org.monstertamers.collection.sha="${COLLECTION_SHA}" \
      org.monstertamers.player.source-sha256="${PLAYER_SOURCE_SHA256}" \
      org.monstertamers.collection.source-sha256="${COLLECTION_SOURCE_SHA256}"
ENTRYPOINT ["sh", "/usr/local/bin/run-collection-acceptance"]
