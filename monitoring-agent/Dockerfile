FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /app
RUN apk add --no-cache maven
COPY pom.xml .
COPY src ./src
RUN mvn -q -DskipTests package

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
RUN addgroup -S pulsyn && adduser -S pulsyn -G pulsyn && mkdir -p /app/agent-data/queue && chown -R pulsyn:pulsyn /app
COPY --from=build /app/target/pulsyn-agent.jar pulsyn-agent.jar
USER pulsyn
ENV PULSYN_AGENT_QUEUE_DIR=/app/agent-data/queue
ENTRYPOINT ["java", "-jar", "/app/pulsyn-agent.jar"]
