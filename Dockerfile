# Public build: plain cards (theme Generic).
# Production adds the private card images and theme:
#   docker buildx build --build-context scg-private=<dir with src/> (see oglimmer.sh)
FROM scratch AS scg-private

FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /src
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src src
RUN mvn -q -B package -DskipTests

FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=build /src/target/scg.jar scg.jar
# empty in the public build; else src/main/resources/<Theme>.theme and src/main/webapp/images/card1-8.png
COPY --from=scg-private / /cards/
ENV CARDS_DIR=/cards \
    BACKUP_DIR=/data \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -Djava.awt.headless=true"
RUN mkdir -p /data && chown 10001 /data
USER 10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "scg.jar"]
