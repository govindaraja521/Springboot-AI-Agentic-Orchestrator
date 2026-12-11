FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system --uid 1001 bankflow
COPY --from=build /app/target/agentic-orchestrator-0.0.1-SNAPSHOT.jar app.jar
USER bankflow
EXPOSE 8085
ENTRYPOINT ["java", "-jar", "app.jar"]