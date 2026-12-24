FROM eclipse-temurin:17-jdk-alpine AS build
WORKDIR /workspace

COPY pom.xml .
COPY src ./src

RUN apk add --no-cache maven && \
    mvn -q dependency:go-offline && \
    mvn -q package -DskipTests

FROM eclipse-temurin:17-jre-alpine AS runtime

LABEL maintainer="Mana Community Team"
LABEL service="mana-community-search"

RUN addgroup -S search && adduser -S search -G search

WORKDIR /app

COPY --from=build /workspace/target/*.jar app.jar

USER search

EXPOSE 8119

ENTRYPOINT ["java", \
    "-XX:+UseContainerSupport", \
    "-XX:MaxRAMPercentage=75.0", \
    "-Djava.security.egd=file:/dev/./urandom", \
    "-jar", "app.jar"]
