FROM maven:3.9.11-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn -q -DskipTests dependency:go-offline
COPY src ./src
RUN mvn -q package

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S bot && adduser -S bot -G bot && mkdir -p /data && chown bot:bot /data
USER bot
WORKDIR /app
COPY --from=build /build/target/social-stats-bot.jar /app/bot.jar
ENV SQLITE_PATH=/data/statbot.db
ENTRYPOINT ["java", "-jar", "/app/bot.jar"]
