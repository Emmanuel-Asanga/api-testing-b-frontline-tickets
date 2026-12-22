# Builds the Frontline Tickets API from its own, unchanged repository.
# compose.yaml supplies that repository as the build context named "api-source".

FROM maven:3.9.16-eclipse-temurin-21 AS build
WORKDIR /api
# Only the build file and source are copied, so a local .env never enters the image.
COPY --from=api-source pom.xml ./
COPY --from=api-source src ./src
# The API's own tests run in its own repository.
RUN mvn --batch-mode --no-transfer-progress -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /api
COPY --from=build /api/target/events-api-*.jar app.jar
USER 1000
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
