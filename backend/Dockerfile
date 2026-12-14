FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml lombok.config ./
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B -q -DskipTests package

# A full JDK: the editor's compile check and local code runs use javac. python3 checks Python syntax (and runs Python
# in local mode); the docker CLI starts the sandbox containers on the host's Docker through the mounted socket. The
# Azure Speech SDK's native library (dictation) needs OpenSSL, ALSA and CA certificates.
FROM eclipse-temurin:21-jdk
RUN apt-get update \
    && apt-get install -y --no-install-recommends python3 curl ca-certificates libssl3t64 libasound2t64 \
    && rm -rf /var/lib/apt/lists/*
COPY --from=docker:cli /usr/local/bin/docker /usr/local/bin/docker
WORKDIR /app
COPY --from=build /src/target/*.jar app.jar
VOLUME /app/data
EXPOSE 8888
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
